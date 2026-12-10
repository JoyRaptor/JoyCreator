package com.fadcam.streaming;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.content.SharedPreferences;
import com.fadcam.Constants;
import com.fadcam.streaming.model.SessionToken;

import java.security.SecureRandom;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages authentication sessions for FadCam Remote access.
 * Handles token generation, validation, storage, and session lifecycle.
 * Thread-safe singleton implementation.
 */
public class RemoteAuthManager {
    private static final String TAG = "RemoteAuthManager";
    private static RemoteAuthManager instance;
    
    private final Context context;
    private final SharedPreferences prefs;
    private final Map<String, SessionToken> activeSessions;
    private final SecureRandom secureRandom;
    private volatile boolean sessionsJustCleared = false;
    
    private RemoteAuthManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        this.activeSessions = new ConcurrentHashMap<>();
        this.secureRandom = new SecureRandom();
        this.trust = new RemoteTrustStore(context);
        loadSessionsFromStorage();
    }
    
    public static synchronized RemoteAuthManager getInstance(Context context) {
        if (instance == null) {
            instance = new RemoteAuthManager(context);
        }
        return instance;
    }
    
    /**
     * Check if authentication is enabled
     */
    public boolean isAuthEnabled() {
        // ON unless the person turned it off on THIS key (B3, 11-15). The old key defaulted to
        // off, and an "off" saved under it in the FadCam days must not carry over.
        return prefs.getBoolean(PREF_LOCK_ON, true);
    }

    /** Remote Studio's lock is on by default; the old FadCam setting is not carried over. */
    private static final String PREF_LOCK_ON = "remote_lock_on_v2";
    /** The six-digit code shown on the phone that opens Remote Studio in a browser. */
    private static final String PREF_PAIRING_CODE = "remote_pairing_code";

    /** The pairing code shown on the phone; made the first time it is asked for. */
    public synchronized String getPairingCode() {
        String code = prefs.getString(PREF_PAIRING_CODE, null);
        if (code == null || code.length() != 6) code = newPairingCode();
        return code;
    }

    /** A fresh pairing code; every browser that was let in has to enter the new one. */
    public synchronized String newPairingCode() {
        String code = String.format(java.util.Locale.US, "%06d", secureRandom.nextInt(1_000_000));
        prefs.edit().putString(PREF_PAIRING_CODE, code).apply();
        clearAllSessions();
        return code;
    }

    private final RemoteLogin gate = new RemoteLogin(new LoginThrottle());
    private final RemoteTrustStore trust;

    /** One sign-in try (code by default, the password when asked); both count in the same lock-out. */
    public RemoteLogin.Result attemptLogin(String address, String entered, boolean viaPassword) {
        return gate.attempt(address, System.currentTimeMillis(), entered, viaPassword, getPairingCode(),
                prefs.getString(Constants.PREF_REMOTE_AUTH_PASSWORD_HASH, null));
    }

    /** Milliseconds this address must wait before another try. */
    public long loginWaitMs(String address) {
        return gate.waitMs(address, System.currentTimeMillis());
    }

    /** True when the phone trusts this request's network (opt-in on, same Wi-Fi, local address). */
    public boolean trustsRequestFrom(String requestIp) {
        return trust.trusts(requestIp);
    }

    public boolean isTrustOn() { return trust.isOn(); }

    /** Switch trust on for the Wi-Fi the phone is on now; false when it cannot read the network's name. */
    public boolean trustThisNetwork() { return trust.trustThisNetwork(); }

    public void stopTrustingNetwork() { trust.turnOff(); }

    /**
     * Enable or disable authentication
     */
    public void setAuthEnabled(boolean enabled) {
        prefs.edit().putBoolean(PREF_LOCK_ON, enabled).apply();
        if (!enabled) {
            clearAllSessions();
        }
        FLog.i(TAG, "Authentication " + (enabled ? "enabled" : "disabled"));
    }
    
    /** Set the password (salted hash, 6 to 64 characters). False when it is not acceptable. */
    public boolean setPassword(String password) {
        String stored = RemotePassword.make(password, secureRandom);
        if (stored == null) return false;
        prefs.edit().putString(Constants.PREF_REMOTE_AUTH_PASSWORD_HASH, stored).apply();
        clearAllSessions();
        return true;
    }

    /** Check a password without counting a try (the caller counts it through {@link #attemptLogin}). */
    public boolean verifyPassword(String password) {
        return RemotePassword.verify(password, prefs.getString(Constants.PREF_REMOTE_AUTH_PASSWORD_HASH, null));
    }

    /** A password from before the salted form is stored: it no longer works, so the person sets it again. */
    public boolean needsPasswordReset() {
        return RemotePassword.isOldFormat(prefs.getString(Constants.PREF_REMOTE_AUTH_PASSWORD_HASH, null));
    }

    public boolean hasPassword() {
        String h = prefs.getString(Constants.PREF_REMOTE_AUTH_PASSWORD_HASH, null);
        return h != null && !h.isEmpty();
    }

    /**
     * Generate new session token
     */
    public SessionToken createSession(String deviceInfo) {
        String token = generateToken();
        long now = System.currentTimeMillis();
        long expiresAt = now + Constants.REMOTE_AUTH_TOKEN_EXPIRY_MS;
        
        SessionToken session = new SessionToken(token, now, expiresAt, deviceInfo);
        activeSessions.put(token, session);
        saveSessionsToStorage();
        
        FLog.i(TAG, "New session created: " + token.substring(0, 8) + "... (expires in 24h)");
        return session;
    }
    
    /**
     * Validate token and return session if valid
     */
    public SessionToken validateToken(String token) {
        if (token == null || token.isEmpty()) {
            return null;
        }
        
        SessionToken session = activeSessions.get(token);
        if (session == null) {
            FLog.d(TAG, "Token not found in active sessions");
            return null;
        }
        
        if (session.isExpired()) {
            FLog.d(TAG, "Token expired");
            activeSessions.remove(token);
            saveSessionsToStorage();
            return null;
        }
        
        return session;
    }
    
    /**
     * Invalidate specific session
     */
    public void revokeSession(String token) {
        if (activeSessions.remove(token) != null) {
            saveSessionsToStorage();
            FLog.i(TAG, "Session revoked: " + token.substring(0, 8) + "...");
        }
    }
    
    /**
     * Clear all active sessions
     */
    public void clearAllSessions() {
        int count = activeSessions.size();
        activeSessions.clear();
        saveSessionsToStorage();
        sessionsJustCleared = true;  // Set flag for real-time detection
        FLog.i(TAG, "Cleared " + count + " session(s)");
    }
    
    /**
     * Check if sessions were just cleared and reset the flag
     */
    public boolean checkAndResetSessionsClearedFlag() {
        boolean wasClearedJustNow = sessionsJustCleared;
        sessionsJustCleared = false;
        return wasClearedJustNow;
    }
    
    /**
     * Get all active sessions
     */
    public Map<String, SessionToken> getActiveSessions() {
        // Remove expired sessions
        activeSessions.entrySet().removeIf(entry -> entry.getValue().isExpired());
        saveSessionsToStorage();
        return new ConcurrentHashMap<>(activeSessions);
    }
    
    /**
     * Get auto-lock timeout in minutes (0 = never)
     */
    public int getAutoLockTimeout() {
        return prefs.getInt(Constants.PREF_REMOTE_AUTH_AUTO_LOCK_TIMEOUT, 0);
    }
    
    /**
     * Set auto-lock timeout in minutes (0 = never)
     */
    public void setAutoLockTimeout(int minutes) {
        prefs.edit().putInt(Constants.PREF_REMOTE_AUTH_AUTO_LOCK_TIMEOUT, minutes).apply();
        FLog.i(TAG, "Auto-lock timeout set to: " + (minutes == 0 ? "Never" : minutes + " minutes"));
    }
    
    /**
     * Generate cryptographically secure random token
     */
    private String generateToken() {
        return UUID.randomUUID().toString().replace("-", "");
    }
    
    /**
     * Save active sessions to SharedPreferences
     */
    private void saveSessionsToStorage() {
        StringBuilder json = new StringBuilder("[");
        boolean first = true;
        
        for (SessionToken session : activeSessions.values()) {
            if (!first) json.append(",");
            json.append(session.toJson());
            first = false;
        }
        
        json.append("]");
        prefs.edit().putString(Constants.PREF_REMOTE_AUTH_SESSIONS, json.toString()).apply();
    }
    
    /**
     * Load sessions from SharedPreferences
     */
    private void loadSessionsFromStorage() {
        String json = prefs.getString(Constants.PREF_REMOTE_AUTH_SESSIONS, "[]");
        
        if (json.equals("[]")) {
            return;
        }
        
        try {
            // Simple JSON array parsing
            json = json.substring(1, json.length() - 1); // Remove [ and ]
            
            if (json.trim().isEmpty()) {
                return;
            }
            
            // Split by },{
            String[] sessionJsons = json.split("\\},\\{");
            
            for (String sessionJson : sessionJsons) {
                // Add back braces if removed by split
                if (!sessionJson.startsWith("{")) sessionJson = "{" + sessionJson;
                if (!sessionJson.endsWith("}")) sessionJson = sessionJson + "}";
                
                SessionToken session = SessionToken.fromJson(sessionJson);
                if (session != null && session.isValid()) {
                    activeSessions.put(session.getToken(), session);
                }
            }
            
            FLog.i(TAG, "Loaded " + activeSessions.size() + " active session(s)");
        } catch (Exception e) {
            FLog.e(TAG, "Failed to load sessions from storage", e);
            activeSessions.clear();
        }
    }
}
