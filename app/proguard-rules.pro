# Tesseract4Android keeps its JNI bridge in these packages.
-keep class com.googlecode.leptonica.android.** { *; }
-keep class com.googlecode.tesseract.android.** { *; }

# ML Kit loads model classes reflectively.
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
