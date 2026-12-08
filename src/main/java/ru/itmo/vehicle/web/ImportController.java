package ru.itmo.vehicle.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import ru.itmo.vehicle.domain.UserPrincipal;
import ru.itmo.vehicle.service.importing.ImportHistoryPage;
import ru.itmo.vehicle.service.importing.ImportHistoryService;
import ru.itmo.vehicle.service.importing.ImportService;

@RestController
@RequestMapping("/api/imports")
public class ImportController {
    private final ImportService importService;
    private final ImportHistoryService historyService;
    private final WebMapper mapper;

    public ImportController(ImportService importService, ImportHistoryService historyService, WebMapper mapper) {
        this.importService = importService;
        this.historyService = historyService;
        this.mapper = mapper;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ImportResultDto upload(@RequestParam("file") MultipartFile file,
                                  @SessionAttribute(AuthInterceptor.SESSION_USER) UserPrincipal principal) {
        return mapper.toDto(importService.importFile(file, principal));
    }

    @GetMapping
    public ImportPageDto history(@RequestParam(defaultValue = "1") int page,
                                 @RequestParam(defaultValue = "20") int size,
                                 @SessionAttribute(AuthInterceptor.SESSION_USER) UserPrincipal principal) {
        ImportHistoryPage result = historyService.page(principal, page, size);
        return new ImportPageDto(result.items().stream().map(mapper::toDto).toList(),
                result.total(), result.page(), result.size());
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long id,
            @SessionAttribute(AuthInterceptor.SESSION_USER) UserPrincipal principal) {
        var file = historyService.download(principal, id);
        String encodedName = java.net.URLEncoder.encode(file.fileName(), java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename*=UTF-8''" + encodedName)
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(new InputStreamResource(file.inputStream()));
    }
}
