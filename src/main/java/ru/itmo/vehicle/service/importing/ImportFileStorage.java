package ru.itmo.vehicle.service.importing;

import io.minio.MinioClient;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.PutObjectArgs;
import io.minio.GetObjectArgs;
import io.minio.RemoveObjectArgs;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.UUID;

@Service
public class ImportFileStorage {
    private final MinioClient client;
    private final String bucket;

    public ImportFileStorage(@Value("${app.storage.endpoint}") String endpoint,
                             @Value("${app.storage.access-key}") String accessKey,
                             @Value("${app.storage.secret-key}") String secretKey,
                             @Value("${app.storage.bucket}") String bucket) {
        this.client = MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build();
        this.bucket = bucket;
    }

    public String store(byte[] bytes, String contentType) {
        String key = UUID.randomUUID() + ".csv";
        try {
            if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build()))
                client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            client.putObject(PutObjectArgs.builder().bucket(bucket).object(key)
                    .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                    .contentType(contentType == null ? "text/csv" : contentType).build());
            return key;
        } catch (Exception e) { throw new IllegalStateException("Не удалось сохранить файл импорта в MinIO", e); }
    }

    public InputStream open(String key) {
        try { return client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build()); }
        catch (Exception e) { throw new IllegalStateException("Не удалось скачать файл импорта из MinIO", e); }
    }

    public void deleteQuietly(String key) {
        if (key == null) return;
        try { client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build()); }
        catch (Exception ignored) { /* compensation can be retried operationally */ }
    }
}
