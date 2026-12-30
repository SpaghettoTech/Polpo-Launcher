package io.github.spaghettotech.polpo;

import android.app.admin.DeviceAdminReceiver;

/**
 * Minimal DeviceAdminReceiver required by DevicePolicyManager.lockNow()
 * Used for the double-tap-to-sleep feature.
 */
public class AdminReceiver extends DeviceAdminReceiver {
    // No extra implementation needed for force-lock
}
