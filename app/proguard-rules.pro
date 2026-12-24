# Visage does not enable minification for release builds yet.
# Keep JNI entry points if minification is turned on in the future.
-keepclasseswithmembers class com.nixpix.visage.engine.NativeEngine {
    native <methods>;
}
