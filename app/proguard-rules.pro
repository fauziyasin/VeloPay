# Add project specific ProGuard rules here.
# Preserve 2C2P PGW SDK classes and Firestore models for release builds
-keep class com.ccpp.pgw.sdk.** { *; }
-dontwarn com.ccpp.pgw.sdk.**
-keepattributes Signature,InnerClasses,EnclosingMethod
