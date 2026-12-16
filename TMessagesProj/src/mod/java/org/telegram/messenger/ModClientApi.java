package org.telegram.messenger;

final class ModClientApi {
    static {
        System.loadLibrary("personal_client");
    }

    private ModClientApi() {}
    static native int id();
    // BuildVars must never cache the on-device hash. Only PhoneView supplies it at sign-in.
    static String hash() { return ""; }
}
