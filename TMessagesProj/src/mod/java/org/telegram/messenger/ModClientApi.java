package org.telegram.messenger;

final class ModClientApi {
    static {
        System.loadLibrary("personal_client");
    }

    private ModClientApi() {}
    static native int id();
    static native String hash();
}
