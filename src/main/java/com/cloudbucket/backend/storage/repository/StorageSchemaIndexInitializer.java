package com.cloudbucket.backend.storage.repository;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

@Component
public class StorageSchemaIndexInitializer implements SmartInitializingSingleton {

    private final DataSource dataSource;

    public StorageSchemaIndexInitializer(DataSource dataSource, EntityManagerFactory entityManagerFactory) {
        this.dataSource = dataSource;
        Objects.requireNonNull(entityManagerFactory, "EntityManagerFactory must be initialized");
    }

    @Override
    public void afterSingletonsInstantiated() {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            if (!"PostgreSQL".equalsIgnoreCase(metaData.getDatabaseProductName())) {
                return;
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("""
                        CREATE UNIQUE INDEX IF NOT EXISTS uq_folders_root_name_ci
                        ON folders (owner_id, LOWER(name))
                        WHERE parent_id IS NULL
                        """);
                statement.execute("""
                        CREATE UNIQUE INDEX IF NOT EXISTS uq_folders_child_name_ci
                        ON folders (owner_id, parent_id, LOWER(name))
                        WHERE parent_id IS NOT NULL
                        """);
                statement.execute("""
                        CREATE UNIQUE INDEX IF NOT EXISTS uq_files_root_name_ci
                        ON files (owner_id, LOWER(original_name))
                        WHERE folder_id IS NULL
                        """);
                statement.execute("""
                        CREATE UNIQUE INDEX IF NOT EXISTS uq_files_folder_name_ci
                        ON files (owner_id, folder_id, LOWER(original_name))
                        WHERE folder_id IS NOT NULL
                        """);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to initialize PostgreSQL storage unique indexes", ex);
        }
    }
}
