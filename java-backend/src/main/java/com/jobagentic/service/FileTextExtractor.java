package com.jobagentic.service;

import java.io.IOException;

public interface FileTextExtractor {
    String extractText(byte[] fileData, String fileName) throws IOException;
}
