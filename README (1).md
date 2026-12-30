# SH7BOR Downloader 0.3 (untested: never compiled)

Build: open this folder in Android Studio (JDK 17+, SDK 35), sync, then Build > Build APK(s).
APK: app/build/outputs/apk/debug/app-debug.apk. Install it on Android 10 or newer.

Supported: direct https links to video/audio files you are allowed to download.
Not supported: YouTube, Instagram, Facebook, TikTok, X.

Libraries: Compose, Material 3, Activity, Lifecycle, Room (KSP), JUnit. Downloads use WorkManager 2.10.0 with HTTP Range resume.
Tests: run testDebugUnitTest from Android Studio (not yet run).
The Gradle wrapper jar is not included; Android Studio or a local Gradle 8.10.3 is needed.

Pending: MP3 conversion, quality and bitrate selection, thumbnail, duration, internal player,
analysis/About screens, UI polish and animations, Gradle Wrapper jar and scripts, APK.

<div dir="rtl">

## تنزيل APK من GitHub Actions

1. أنشئ مستودعًا على GitHub وارفع محتويات هذا المجلد إلى فرع `main`، بحيث يكون `settings.gradle.kts` في جذر المستودع. تأكد من رفع المجلد المخفي `.github`.
2. افتح تبويب **Actions** ثم **Build APK**. يبدأ البناء تلقائيًا مع كل push، أو اضغط **Run workflow**.
3. انتظر حتى تظهر علامة النجاح الخضراء.
4. افتح صفحة التشغيل، ومن قسم **Artifacts** في أسفلها نزّل `SH7BOR-debug-apk` (يلزم تسجيل الدخول).
5. فك ضغط الملف وثبّت `app-debug.apk` على Android 10 أو أحدث، واسمح بالتثبيت من مصادر غير معروفة.

إذا ظهرت علامة حمراء فافتح الخطوة الفاشلة وانسخ رسالة الخطأ.

**Gradle Wrapper:** غير مرفق، ويُنشئه سير العمل. يمكنك تنزيل `gradle-wrapper` من Artifacts وإضافة ملفاته إلى المستودع.

نسخة debug للتجربة فقط. قد يتطلب تحديثها حذف النسخة السابقة لأن مفتاح التوقيع قد يختلف بين عمليات البناء.

</div>
