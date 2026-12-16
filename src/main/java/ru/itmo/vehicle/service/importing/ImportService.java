package ru.itmo.vehicle.service.importing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.multipart.MultipartFile;
import ru.itmo.vehicle.domain.ImportOperation;
import ru.itmo.vehicle.exception.ConflictException;
import ru.itmo.vehicle.exception.ImportFailedException;
import ru.itmo.vehicle.exception.ValidationException;
import ru.itmo.vehicle.domain.UserPrincipal;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ImportService {
    private static final Logger log = LoggerFactory.getLogger(ImportService.class);
    private static final int MAX_TRANSACTION_ATTEMPTS = 3;
    private final CsvVehicleParser parser;
    private final VehicleImportTxService importTxService;
    private final ImportHistoryService historyService;
    private final ImportFileStorage fileStorage;
    private final StorageCleanupService storageCleanupService;
    private final boolean failAfterStorage;

    @Autowired
    public ImportService(CsvVehicleParser parser,
                         VehicleImportTxService importTxService,
                         ImportHistoryService historyService,
                         ImportFileStorage fileStorage,
                         StorageCleanupService storageCleanupService,
                         @Value("${app.import.fail-after-storage:false}") boolean failAfterStorage) {
        this.parser = parser;
        this.importTxService = importTxService;
        this.historyService = historyService;
        this.fileStorage = fileStorage;
        this.storageCleanupService = storageCleanupService;
        this.failAfterStorage = failAfterStorage;
    }

    public ImportService(CsvVehicleParser parser, VehicleImportTxService importTxService,
                         ImportHistoryService historyService) {
        this(parser, importTxService, historyService, null, null, false);
    }

    public ImportResult importFile(MultipartFile file, UserPrincipal principal) {
        String fileName = file == null ? null : file.getOriginalFilename();
        ImportOperation operation = historyService.start(principal, fileName);
        Integer totalRows = null;
        String storageKey = null;

        try {
            validateFile(file);
            List<VehicleImportRow> rows;
            byte[] bytes;
            try (InputStream inputStream = file.getInputStream()) {
                bytes = inputStream.readAllBytes();
                rows = parser.parse(new ByteArrayInputStream(bytes));
            } catch (IOException exception) {
                throw new ValidationException(Map.of("file", "Не удалось прочитать файл: " + exception.getMessage()));
            }
            totalRows = rows.size();
            storageKey = fileStorage.store(bytes, file.getContentType());
            if (failAfterStorage) throw new IllegalStateException("Тестовый сбой после сохранения в объектное хранилище");
            return importRowsWithRetry(rows, operation.getId(), storageKey);
        } catch (ValidationException exception) {
            compensate(storageKey);
            historyService.markFailed(operation.getId(), exception.getMessage(), totalRows);
            throw new ImportFailedException(operation.getId(), totalRows, exception.getFieldErrors());
        } catch (ConflictException exception) {
            compensate(storageKey);
            historyService.markFailed(operation.getId(), exception.getMessage(), totalRows);
            throw new ImportFailedException(operation.getId(), totalRows, exception.getFieldErrors());
        } catch (RuntimeException exception) {
            compensate(storageKey);
            historyService.markFailed(operation.getId(), exception.getMessage(), totalRows);
            throw new ImportFailedException(operation.getId(), totalRows,
                    Map.of("general", "Ошибка импорта: " + safeMessage(exception)));
        }
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ValidationException(Map.of("file", "Файл не выбран или пуст"));
        }
        String fileName = file.getOriginalFilename();
        if (fileName == null || !fileName.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new ValidationException(Map.of("file", "Поддерживаются только файлы формата .csv"));
        }
    }

    private String safeMessage(RuntimeException exception) {
        return exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
    }

    private ImportResult importRowsWithRetry(List<VehicleImportRow> rows, Long operationId, String storageKey) {
        for (int attempt = 1; ; attempt++) {
            try {
                return importTxService.importRows(rows, operationId, storageKey);
            } catch (RuntimeException exception) {
                if (attempt >= MAX_TRANSACTION_ATTEMPTS || !isRetryableTransactionConflict(exception)) {
                    throw exception;
                }
                try {
                    Thread.sleep(20L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw exception;
                }
            }
        }
    }

    private boolean isRetryableTransactionConflict(Throwable throwable) {
        for (Throwable current = throwable; current != null; current = current.getCause()) {
            if (current instanceof SQLException sqlException) {
                String state = sqlException.getSQLState();
                if ("40001".equals(state) || "40P01".equals(state)) return true;
            }
            if (current instanceof org.hibernate.JDBCException jdbcException) {
                String state = jdbcException.getSQLState();
                if ("40001".equals(state) || "40P01".equals(state)) return true;
            }
        }
        return false;
    }

    private void compensate(String key) {
        if (fileStorage == null || key == null) return;
        boolean deleted = false;
        try {
            deleted = fileStorage.deleteQuietly(key);
        } catch (RuntimeException exception) {
            log.error("Ошибка удаления объекта импорта {} из хранилища", key, exception);
        }
        if (!deleted && storageCleanupService != null) {
            try {
                storageCleanupService.scheduleCleanup(key, fileStorage.getBucket(),
                        "deleteQuietly failed after 3 attempts");
            } catch (RuntimeException exception) {
                log.error("Не удалось запланировать фоновую очистку объекта импорта {} из bucket {}",
                        key, fileStorage.getBucket(), exception);
            }
        }
    }
}
