package com.aaronsr.nothingtv;

import android.bluetooth.*;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.BatteryState;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.view.InputDevice;
import java.util.*;

final class Accessories {
    // Algunos fabricantes exponen estos datos adicionales mediante BluetoothDevice.
    private static Object optional(BluetoothDevice device, String method) {
        try {
            return BluetoothDevice.class.getMethod(method).invoke(device);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    static List<Ui.Accessory> connected(Context context) {
        List<Ui.Accessory> result = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                != PackageManager.PERMISSION_GRANTED) return result;
        try {
            BluetoothManager manager = context.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null || !adapter.isEnabled()) return result;
            AudioDeviceInfo[] outputs = context.getSystemService(AudioManager.class)
                    .getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            int[] ids = InputDevice.getDeviceIds();
            for (BluetoothDevice device : adapter.getBondedDevices()) {
                String name = device.getName();
                if (name == null || name.isEmpty()) continue;
                InputDevice input = null;
                for (int id : ids) {
                    InputDevice candidate = InputDevice.getDevice(id);
                    if (candidate != null && !candidate.isVirtual() && (candidate.getName().equals(name)
                            || candidate.getName().startsWith(name + " "))) {
                        input = candidate;
                        break;
                    }
                }
                BluetoothClass typeInfo = device.getBluetoothClass();
                // Omitir el mando de la TV, conservando los mandos de juegos.
                if (name.equalsIgnoreCase("Thomson RC222G") ||
                        (typeInfo != null && (typeInfo.getDeviceClass() & 0x1F3C) == 0x050C)) continue;
                boolean audio = false;
                for (AudioDeviceInfo out : outputs) {
                    int type = out.getType();
                    if (type != AudioDeviceInfo.TYPE_BLUETOOTH_A2DP && type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                            && type != AudioDeviceInfo.TYPE_BLE_HEADSET && type != AudioDeviceInfo.TYPE_BLE_SPEAKER) continue;
                    if (Build.VERSION.SDK_INT >= 28 ? device.getAddress().equalsIgnoreCase(out.getAddress())
                            : name.contentEquals(out.getProductName())) audio = true;
                }
                Object connected = optional(device, "isConnected");
                if (Boolean.FALSE.equals(connected) || (connected == null && !audio && input == null)) continue;
                Object level = optional(device, "getBatteryLevel");
                int percent = level instanceof Integer ? (int) level : -1;
                if (percent < 0 && input != null && Build.VERSION.SDK_INT >= 31) {
                    BatteryState battery = input.getBatteryState();
                    float capacity = battery.getCapacity();
                    if (battery.isPresent() && capacity >= 0 && capacity <= 1) percent = Math.round(capacity * 100);
                }
                int kind = audio ? 1 : input == null ? 0 : input.supportsSource(InputDevice.SOURCE_GAMEPAD) ? 2 : 0;
                result.add(new Ui.Accessory(name, kind, percent));
            }
        } catch (RuntimeException ignored) { /* Puede apagarse Bluetooth durante la lectura. */ }
        return result;
    }
}
