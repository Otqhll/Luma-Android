-keep class org.telegram.messenger.ModClientApi { *; }

# MediaPipe Tasks GenAI 0.10.32 ships no consumer rules. These native exports and the
# callback held as Object by JNI are resolved by exact names, even with no Java caller.
-keepclasseswithmembers,includedescriptorclasses class com.google.mediapipe.tasks.genai.llminference.LlmTaskRunner {
    native <methods>;
}
-keep interface com.google.mediapipe.tasks.genai.llminference.LlmTaskRunnerDelegate {
    void onAsyncResponse(byte[]);
}
-keepclassmembers class * implements com.google.mediapipe.tasks.genai.llminference.LlmTaskRunnerDelegate {
    void onAsyncResponse(byte[]);
}

# Java Lite reflects on schema field names in the serialized engine/session/response protocol.
# Scope the protobuf upstream mitigation to this dependency's generated messages only.
-keep class com.google.mediapipe.tasks.genai.llminference.jni.proto.** extends com.google.protobuf.GeneratedMessageLite {
    *;
}
