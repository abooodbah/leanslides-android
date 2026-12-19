# The app has no reflection or serialization. Native and JavaScript entry
# points get their keep rules next to the code that needs them.

# libleanslides.so registers NativeCore's methods by class and method name in
# JNI_OnLoad (app/src/main/cpp/jni/LeanSlidesJni.cpp).
-keep class io.github.abooodbah.leanslides.NativeCore {
    native <methods>;
}
