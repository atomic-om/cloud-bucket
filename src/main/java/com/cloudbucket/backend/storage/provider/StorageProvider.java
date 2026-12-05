package com.cloudbucket.backend.storage.provider;

import org.springframework.core.io.Resource;

import java.io.InputStream;

public interface StorageProvider {

    String store(InputStream inputStream, String storageKey);

    Resource loadAsResource(String storageKey);

    void deleteIfExists(String storageKey);
}
