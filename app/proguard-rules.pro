-keepattributes *Annotation*, InnerClasses
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn androidx.camera.**
# The text reader is called from its own native code by name.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-keep class net.zetetic.database.** { *; }
# The PDF reader finds its password handlers by name.
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
