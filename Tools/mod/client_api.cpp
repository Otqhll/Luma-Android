#include <jni.h>
#include <stdint.h>

// The build supplies randomized shares on the compiler's stdin. The two shares
// reside in the same library, so this only keeps literals out of the binary.
namespace {
const volatile uint32_t client_id[2] = { ID_SHARES };
}

extern "C" JNIEXPORT jint JNICALL
Java_org_telegram_messenger_ModClientApi_id(JNIEnv *, jclass) {
    return static_cast<jint>(client_id[0] ^ client_id[1]);
}
