package ru.itmo.vehicle.service.importing;

import io.minio.MinioClient;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.PutObjectArgs;
import io.minio.GetObjectArgs;
import io.minio.RemoveObjectArgs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.UUID;

@Service
public class ImportFileStorage {
    private static final Logger log = LoggerFactory.getLogger(ImportFileStorage.class);

    private final MinioClient client;
    private final String bucket;
    private boolean bucketReady;

    @Autowired
    public ImportFileStorage(@Value("${app.storage.endpoint}") String endpoint,
                             @Value("${app.storage.access-key}") String accessKey,
                             @Value("${app.storage.secret-key}") String secretKey,
                             @Value("${app.storage.bucket}") String bucket) {
        this(MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build(), bucket);
    }

    ImportFileStorage(MinioClient client, String bucket) {
        this.client = client;
        this.bucket = bucket;
    }

    public String getBucket() {
        return bucket;
    }

    public String store(byte[] bytes, String contentType) {
        String key = UUID.randomUUID() + ".csv";
        try {
            ensureBucketExists();
            client.putObject(PutObjectArgs.builder().bucket(bucket).object(key)
                    .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                    .contentType(contentType == null ? "text/csv" : contentType).build());
            return key;
        } catch (Exception e) { throw new IllegalStateException("Не удалось сохранить файл импорта в S3-хранилище", e); }
    }

    private synchronized void ensureBucketExists() throws Exception {
        if (bucketReady) {
            return;
        }
        if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
            client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }
        bucketReady = true;
    }

    public InputStream open(String key) {
        try { return client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build()); }
        catch (Exception e) { throw new IllegalStateException("Не удалось скачать файл импорта из S3-хранилища", e); }
    }

    /**
     * Удаляет объект из MinIO. Бросает исключение при ошибке — используется StorageCleanupService
     * для повторных попыток в фоновом режиме.
     */
    public void deleteObject(String key) {
        try {
            client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось удалить объект " + key + " из bucket " + bucket, e);
        }
    }

    public boolean deleteQuietly(String key) {
        if (key == null) return true;
        int attempts = 3;
        long delayMillis = 500;
        Exception last = null;
        for (int i = 0; i < attempts; i++) {
            try {
                deleteObject(key);
                return true;
            } catch (Exception exception) {
                last = exception;
                if (i < attempts - 1) {
                    try { Thread.sleep(delayMillis); } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        log.warn("Удаление объекта импорта {} из bucket {} прервано; попытка {} из {}",
                                key, bucket, i + 1, attempts, interrupted);
                        return false;
                    }
                    delayMillis *= 2;
                }
            }
        }
        log.error("Не удалось удалить объект импорта {} из bucket {} после {} попыток; запланирована фоновая очистка",
                key, bucket, attempts, last);
        return false;
    }
}
