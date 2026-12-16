#include <jni.h>
#include <stdint.h>

// The build supplies randomized shares on the compiler's stdin. The two shares
// reside in the same library, so this only keeps literals out of the binary.
namespace {
const volatile uint32_t client_id[2] = { ID_SHARES };
const volatile unsigned char client_hash[64] = { HASH_SHARES };
}

extern "C" JNIEXPORT jint JNICALL
Java_org_telegram_messenger_ModClientApi_id(JNIEnv *, jclass) {
    return static_cast<jint>(client_id[0] ^ client_id[1]);
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_telegram_messenger_ModClientApi_hash(JNIEnv *env, jclass) {
    char value[33] = {};
    for (unsigned i = 0; i < 32; ++i) {
        value[i] = static_cast<char>(client_hash[i] ^ client_hash[32 + i]);
    }
    return env->NewStringUTF(value);
}
