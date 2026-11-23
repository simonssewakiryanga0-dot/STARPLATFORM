package com.starplatform.modules.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Granular RBAC permission entity (e.g., student.create, marks.enter, institution.manage).
 */
@Entity
@Table(name = "permissions")
public class Permission {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "permission_code", nullable = false, unique = true, length = 120)
    private String permissionCode;

    @Column(name = "permission_name", nullable = false, length = 150)
    private String permissionName;

    @Column(name = "module_name", nullable = false, length = 100)
    private String moduleName;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    public UUID getId() { return id; }
    public String getPermissionCode() { return permissionCode; }
    public String getPermissionName() { return permissionName; }
    public String getModuleName() { return moduleName; }
    public String getDescription() { return description; }
}
