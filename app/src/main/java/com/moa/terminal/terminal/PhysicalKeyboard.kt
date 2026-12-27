package com.moa.terminal.terminal

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.InputDevice
import android.hardware.input.InputManager

/**
 * True when Android reports an exposed hardware keyboard or a real alphabetic input device.
 * A connected hardware keyboard should not suppress keyboard focus: the terminal still accepts
 * every key, it only avoids opening the on-screen IME by default.
 */
internal fun isPhysicalKeyboardConnected(context: Context): Boolean {
    if (hasExposedHardwareKeyboard(context.resources.configuration)) {
        return true
    }
    val inputManager = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
        ?: return false
    return inputManager.inputDeviceIds.any { id ->
        if (id < 0) return@any false
        val device = inputManager.getInputDevice(id) ?: return@any false
        val isVirtual = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && device.isVirtual
        !isVirtual &&
            device.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC &&
            (device.sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD
    }
}

internal fun hasExposedHardwareKeyboard(configuration: Configuration): Boolean =
    configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
