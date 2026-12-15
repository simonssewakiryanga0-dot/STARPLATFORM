package com.starplatform.infrastructure.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Local file storage settings (abstracted so S3-compatible object storage can be plugged in for production).
 */
@Component
@ConfigurationProperties(prefix = "star.storage")
public class StorageProperties {

    private String localPath = "./storage/uploads";
    private long maxImageBytes = 5L * 1024 * 1024; // 5 MB

    public String getLocalPath() { return localPath; }
    public void setLocalPath(String localPath) { this.localPath = localPath; }

    public long getMaxImageBytes() { return maxImageBytes; }
    public void setMaxImageBytes(long maxImageBytes) { this.maxImageBytes = maxImageBytes; }
}
