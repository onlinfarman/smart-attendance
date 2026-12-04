# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.kts.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Keep Firestore / Firebase model classes (data classes are serialized by name).
-keep class com.smartattendance.app.data.** { *; }

# ML Kit
-dontwarn com.google.mlkit.**
