package ru.itmo.vehicle.service.importing;
import java.io.InputStream;
public record ImportDownload(String fileName, InputStream inputStream) { }
