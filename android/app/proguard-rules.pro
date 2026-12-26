-keep class com.android.vending.billing.** { *; }
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.android.gms.**
# pdfbox-android (Word Finder) optionally references a JPEG-2000 decoder we don't ship.
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn org.apache.fontbox.**
-keep class com.tom_roush.pdfbox.** { *; }

# LiteRT (Video Studio face engine): the interpreter's Java side is reached from native code.
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**

# Old-video reader (14 Dec): libtenzyff.so finds these by name.
-keep class com.handytools.app.tools.power.LegacyNative { native <methods>; }

# formats-100: archive readers. Optional codecs commons-compress can call but Tenzy doesn't ship.
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
-dontwarn org.osgi.**
-dontwarn org.slf4j.**
-dontwarn java.lang.invoke.**
-dontwarn javax.crypto.**
-keep class org.tukaani.xz.** { *; }
-keep class me.zhanghai.android.libarchive.** { *; }
