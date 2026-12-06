package ru.artemzozula.mobileindicator;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

record SetupCheckpoint(String mode, String profileId, String gateway, long networkHandle,
                       String originalSsid, String targetSsid, int step, boolean wifiSaved,
                       boolean verifyWan, long startedAt) {
    private static final long MAX_AGE = 2 * 60 * 60_000L;

    boolean matches(String currentGateway, long currentHandle, String currentSsid) {
        if (!gateway.equals(currentGateway)) return false;
        if (currentSsid.isEmpty()) return networkHandle == currentHandle;
        return currentSsid.equals(originalSsid) || currentSsid.equals(targetSsid)
                || (originalSsid.isEmpty() && networkHandle == currentHandle);
    }

    static SetupCheckpoint read(Context context) {
        try {
            JSONObject data = readJson(file(context));
            long start = data.getLong("startedAt");
            long age = System.currentTimeMillis() - start;
            if (age < 0 || age > MAX_AGE) return null;
            long handle = Math.abs(data.optLong("bootEpoch", 0) - bootEpoch()) < 120_000
                    ? data.getLong("networkHandle") : -1;
            return new SetupCheckpoint(data.getString("mode"), data.optString("profileId"),
                    data.getString("gateway"), handle, data.optString("originalSsid"),
                    data.optString("targetSsid"), data.getInt("step"), data.optBoolean("wifiSaved"),
                    data.optBoolean("verifyWan"), start);
        } catch (IOException | JSONException error) {
            return null;
        }
    }

    boolean write(Context context) {
        try {
            writeJson(file(context), new JSONObject().put("mode", mode).put("profileId", profileId)
                    .put("gateway", gateway).put("networkHandle", networkHandle)
                    .put("originalSsid", originalSsid).put("targetSsid", targetSsid).put("step", step)
                    .put("wifiSaved", wifiSaved).put("verifyWan", verifyWan).put("startedAt", startedAt)
                    .put("bootEpoch", bootEpoch()));
            return true;
        } catch (IOException | JSONException error) {
            return false;
        }
    }

    static void clear(Context context) { file(context).delete(); }

    private static long bootEpoch() {
        return System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime();
    }

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), "router-setup.json"));
    }

    static JSONObject readJson(AtomicFile file) throws IOException, JSONException {
        return new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
    }

    static void writeJson(AtomicFile file, JSONObject data) throws IOException {
        FileOutputStream output = file.startWrite();
        try {
            output.write(data.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(output);
        } catch (IOException error) {
            file.failWrite(output);
            throw error;
        }
    }
}
