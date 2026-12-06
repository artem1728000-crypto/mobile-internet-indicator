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
import java.nio.charset.StandardCharsets;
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
    record Profile(String id, String title, String prefix, boolean fixedWan, String iv, String secret) {
        boolean hasPassword() { return !secret.isEmpty(); }
    }

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), "setup-profiles.json"));
    }

    static List<Profile> read(Context context) {
        List<Profile> profiles = new ArrayList<>();
        try {
            JSONArray items = SetupCheckpoint.readJson(file(context)).getJSONArray("profiles");
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                profiles.add(new Profile(item.getString("id"), item.getString("title"), item.getString("prefix"),
                        item.getBoolean("fixedWan"), item.optString("iv"), item.optString("secret")));
            }
        } catch (IOException | JSONException ignored) { }
        return profiles;
    }

    static Profile find(Context context, String id) {
        for (Profile profile : read(context)) if (profile.id().equals(id)) return profile;
        return DEFAULT;
    }

    static void save(Context context, Profile profile) throws IOException, JSONException {
        List<Profile> profiles = read(context);
        int slot = 0;
        while (slot < profiles.size() && !profiles.get(slot).id().equals(profile.id())) slot++;
        if (slot == profiles.size()) profiles.add(profile);
        else profiles.set(slot, profile);
        write(context, profiles);
    }

    static void remove(Context context, String id) throws IOException, JSONException {
        List<Profile> profiles = read(context);
        profiles.removeIf(profile -> profile.id().equals(id));
        write(context, profiles);
    }

    private static void write(Context context, List<Profile> profiles) throws IOException, JSONException {
        JSONArray items = new JSONArray();
        for (Profile profile : profiles) items.put(new JSONObject().put("id", profile.id())
                .put("title", profile.title()).put("prefix", profile.prefix()).put("fixedWan", profile.fixedWan())
                .put("iv", profile.iv()).put("secret", profile.secret()));
        SetupCheckpoint.writeJson(file(context), new JSONObject().put("profiles", items));
    }

    static Profile withPassword(Profile profile, String password) throws GeneralSecurityException, IOException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(true));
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

    static void migrateLegacy(Context context, String manufacturer, android.content.SharedPreferences preferences,
                              String preferenceKey) {
        String value = preferences.getString(preferenceKey, "");
        if (!validPassword(value)) return;
        String id = "legacy-" + manufacturer;
        try {
            if (find(context, id).id().isEmpty()) {
                Profile encrypted = withPassword(new Profile(id, "Прежний пароль · " + manufacturer, "", true, "", ""), value);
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
