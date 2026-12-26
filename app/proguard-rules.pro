-keepattributes *Annotation*, InnerClasses
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-keep class net.zetetic.database.** { *; }
# The PDF reader finds its password handlers by name.
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
