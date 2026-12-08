package com.island.dynamic.shizuku;

/**
 * Shizuku UserService interface running with shell/root privileges to grant
 * WRITE_SECURE_SETTINGS so the Advanced Status Bar icon_blacklist mode works without USB debugging.
 */
interface IShellGrantService {
    void destroy() = 16777114;
    boolean grantWriteSecureSettings(String targetPackage) = 1;
    boolean revokeWriteSecureSettings(String targetPackage) = 2;
}
