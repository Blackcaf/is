package ru.itmo.vehicle.service.importing;

import io.minio.MinioClient;
import io.minio.RemoveObjectArgs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class ImportFileStorageTest {
    private MinioClient client;
    private ImportFileStorage storage;

    @BeforeEach
    void setUp() {
        client = mock(MinioClient.class);
        storage = new ImportFileStorage(client, "vehicle-imports");
    }

    @Test
    void deleteQuietlyDeletesOnFirstAttempt() throws Exception {
        long started = System.nanoTime();

        boolean deleted = storage.deleteQuietly("key");

        long elapsedMillis = (System.nanoTime() - started) / 1_000_000L;
        assertTrue(deleted);
        verify(client, times(1)).removeObject(any(RemoveObjectArgs.class));
        assertTrue(elapsedMillis < 500, "Удаление с первой попытки не должно ждать");
    }

    @Test
    void deleteQuietlyRetriesAfterFirstFailure() throws Exception {
        doThrow(new IOException("first failure"))
                .doNothing()
                .when(client).removeObject(any(RemoveObjectArgs.class));
        long started = System.nanoTime();

        boolean deleted = storage.deleteQuietly("key");

        long elapsedMillis = (System.nanoTime() - started) / 1_000_000L;
        assertTrue(deleted);
        verify(client, times(2)).removeObject(any(RemoveObjectArgs.class));
        assertTrue(elapsedMillis >= 480, "После первой ошибки ожидается пауза около 500 мс, прошло " + elapsedMillis);
    }

    @Test
    void deleteQuietlyRetriesAfterTwoFailures() throws Exception {
        doThrow(new IOException("first failure"))
                .doThrow(new IOException("second failure"))
                .doNothing()
                .when(client).removeObject(any(RemoveObjectArgs.class));
        long started = System.nanoTime();

        boolean deleted = storage.deleteQuietly("key");

        long elapsedMillis = (System.nanoTime() - started) / 1_000_000L;
        assertTrue(deleted);
        verify(client, times(3)).removeObject(any(RemoveObjectArgs.class));
        assertTrue(elapsedMillis >= 1450,
                "После двух ошибок ожидаются паузы 500 + 1000 мс, прошло " + elapsedMillis);
    }

    @Test
    void deleteQuietlyReturnsFalseWhenAllAttemptsFail() throws Exception {
        doThrow(new IOException("always fails"))
                .when(client).removeObject(any(RemoveObjectArgs.class));
        long started = System.nanoTime();

        boolean deleted = storage.deleteQuietly("key");

        long elapsedMillis = (System.nanoTime() - started) / 1_000_000L;
        assertFalse(deleted);
        verify(client, times(3)).removeObject(any(RemoveObjectArgs.class));
        assertTrue(elapsedMillis >= 1450, "Ожидались паузы 500 + 1000 мс, прошло " + elapsedMillis);
    }

    @Test
    void deleteQuietlyRestoresInterruptFlagWhenInterruptedDuringWait() throws Exception {
        doThrow(new IOException("failure"))
                .when(client).removeObject(any(RemoveObjectArgs.class));
        Thread.currentThread().interrupt();
        try {
            long started = System.nanoTime();
            boolean deleted = storage.deleteQuietly("key");
            long elapsedMillis = (System.nanoTime() - started) / 1_000_000L;

            assertFalse(deleted);
            assertTrue(Thread.currentThread().isInterrupted(),
                    "Флаг прерывания должен быть восстановлен");
            verify(client, times(1)).removeObject(any(RemoveObjectArgs.class));
            assertTrue(elapsedMillis < 480, "Ожидание должно прерваться без выдержки 500 мс");
        } finally {
            Thread.interrupted(); // сбросить флаг, чтобы не влиять на следующие тесты
        }
    }
}
