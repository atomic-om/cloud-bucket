package com.cloudbucket.backend.storage.service;

import com.cloudbucket.backend.storage.provider.StorageProvider;
import org.slf4j.Logger;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

final class StorageCleanupUtils {

    private StorageCleanupUtils() {
    }

    static void deleteAfterCommit(StorageProvider storageProvider, List<String> storageKeys, Logger log) {
        if (storageKeys.isEmpty()) {
            return;
        }
        List<String> keysCopy = List.copyOf(storageKeys);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteAllBestEffort(storageProvider, keysCopy, log);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deleteAllBestEffort(storageProvider, keysCopy, log);
            }
        });
    }

    static void deleteOnRollback(StorageProvider storageProvider, String storageKey, Logger log) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    deleteBestEffort(storageProvider, storageKey, log);
                }
            }
        });
    }

    static void deleteBestEffort(StorageProvider storageProvider, String storageKey, Logger log) {
        try {
            storageProvider.deleteIfExists(storageKey);
        } catch (Exception ex) {
            log.warn("Failed to delete storage object {}", storageKey, ex);
        }
    }

    private static void deleteAllBestEffort(StorageProvider storageProvider, List<String> storageKeys, Logger log) {
        for (String storageKey : storageKeys) {
            deleteBestEffort(storageProvider, storageKey, log);
        }
    }
}
