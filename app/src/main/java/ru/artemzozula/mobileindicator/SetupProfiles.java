package ru.artemzozula.mobileindicator;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileLock;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class SetupProfiles {
    static final Profile DEFAULT = new Profile("", "Заводское имя", "", true, "", "");
    private static final String LAST_PASSWORD = "last-password-";
    record Profile(String id, String title, String prefix, boolean fixedWan, String iv, String secret) {
        boolean hasPassword() { return !secret.isEmpty(); }
    }

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), "setup-profiles.json"));
    }

    static List<Profile> read(Context context) {
        List<Profile> profiles = readAll(context);
        profiles.removeIf(profile -> profile.id().startsWith(LAST_PASSWORD));
        return profiles;
    }

    private static synchronized List<Profile> readAll(Context context) {
        try (RandomAccessFile file = lockFile(context); FileLock lock = file.getChannel().lock()) {
            return readUnlocked(context);
        } catch (IOException | JSONException error) {
            return new ArrayList<>();
        }
    }

    private static List<Profile> readUnlocked(Context context) throws IOException, JSONException {
        List<Profile> profiles = new ArrayList<>();
        AtomicFile store = file(context);
        if (!store.getBaseFile().exists() && !new File(store.getBaseFile() + ".bak").exists()) return profiles;
        try {
            JSONArray items = SetupCheckpoint.readJson(store).getJSONArray("profiles");
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                profiles.add(new Profile(item.getString("id"), item.getString("title"), item.getString("prefix"),
                        item.getBoolean("fixedWan"), item.optString("iv"), item.optString("secret")));
            }
        } catch (java.io.FileNotFoundException ignored) { }
        return profiles;
    }

    private static RandomAccessFile lockFile(Context context) throws IOException {
        return new RandomAccessFile(new File(context.getFilesDir(), "setup-profiles.lock"), "rw");
    }

    static Profile find(Context context, String id) {
        for (Profile profile : readAll(context)) if (profile.id().equals(id)) return profile;
        return DEFAULT;
    }

    static synchronized void save(Context context, Profile profile) throws IOException, JSONException {
        try (RandomAccessFile file = lockFile(context); FileLock lock = file.getChannel().lock()) {
            List<Profile> profiles = readUnlocked(context);
            int slot = 0;
            while (slot < profiles.size() && !profiles.get(slot).id().equals(profile.id())) slot++;
            if (slot == profiles.size()) profiles.add(profile);
            else profiles.set(slot, profile);
            write(context, profiles);
        }
    }

    static synchronized void remove(Context context, String id) throws IOException, JSONException {
        try (RandomAccessFile file = lockFile(context); FileLock lock = file.getChannel().lock()) {
            List<Profile> profiles = readUnlocked(context);
            profiles.removeIf(profile -> profile.id().equals(id));
            write(context, profiles);
        }
    }

    private static void write(Context context, List<Profile> profiles) throws IOException, JSONException {
        JSONArray items = new JSONArray();
        for (Profile profile : profiles) items.put(new JSONObject().put("id", profile.id())
                .put("title", profile.title()).put("prefix", profile.prefix()).put("fixedWan", profile.fixedWan())
                .put("iv", profile.iv()).put("secret", profile.secret()));
        SetupCheckpoint.writeJson(file(context), new JSONObject().put("profiles", items));
    }

    static synchronized Profile withPassword(Context context, Profile profile, String password)
            throws GeneralSecurityException, IOException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        try (RandomAccessFile file = lockFile(context); FileLock lock = file.getChannel().lock()) {
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
        }
        cipher.updateAAD(profile.id().getBytes(StandardCharsets.UTF_8));
        return new Profile(profile.id(), profile.title(), profile.prefix(), profile.fixedWan(),
                Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP),
                Base64.encodeToString(cipher.doFinal(password.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP));
    }

    static String password(Profile profile) {
        if (!profile.hasPassword()) return "";
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(false),
                    new GCMParameterSpec(128, Base64.decode(profile.iv(), Base64.NO_WRAP)));
            cipher.updateAAD(profile.id().getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(Base64.decode(profile.secret(), Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (IOException | GeneralSecurityException | IllegalArgumentException error) {
            return "";
        }
    }

    static boolean validPassword(String password) {
        return password.length() >= 8 && password.length() <= 63 && password.matches("[ -~]+");
    }

    static String lastPassword(Context context, String manufacturer) {
        String recent = password(find(context, LAST_PASSWORD + manufacturer));
        return recent.isEmpty() ? password(find(context, "legacy-" + manufacturer)) : recent;
    }

    static void rememberLastPassword(Context context, String manufacturer, String password)
            throws GeneralSecurityException, IOException, JSONException {
        Profile slot = new Profile(LAST_PASSWORD + manufacturer, "", "", false, "", "");
        save(context, withPassword(context, slot, password));
    }

    static void migrateLegacy(Context context, String manufacturer, android.content.SharedPreferences preferences,
                              String preferenceKey) {
        String value = preferences.getString(preferenceKey, "");
        if (!validPassword(value)) return;
        String id = "legacy-" + manufacturer;
        try {
            if (find(context, id).id().isEmpty()) {
                Profile encrypted = withPassword(context,
                        new Profile(id, "Прежний пароль · " + manufacturer, "", true, "", ""), value);
                save(context, encrypted);
            }
            if (password(find(context, id)).equals(value)) preferences.edit().remove(preferenceKey).commit();
        } catch (IOException | JSONException | GeneralSecurityException ignored) {
            // Keep the old value available if the Keystore could not safely migrate it.
        }
    }

    private static SecretKey key(boolean create) throws GeneralSecurityException, IOException {
        String alias = "router-setup-profiles";
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.getKey(alias, null) instanceof SecretKey existing) return existing;
        if (!create) throw new GeneralSecurityException("Profile key is unavailable");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
}
