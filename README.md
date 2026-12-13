# PassAnder

[English](#english) · [فارسی](#فارسی)

## English

### Overview and features

PassAnder is an Android password manager with an offline vault, optional encrypted sync through a self-hosted API, and English and Persian interfaces (LTR and RTL). It organizes logins, Wi-Fi credentials, API keys, secure notes, and recovery-code records into categories. It includes a password generator, on-device password audit, automatic locking, biometric unlock on supported devices, device management, trusted-device QR pairing, and account TOTP.

### Screenshots

Captured in the running Android app using an isolated offline demo build and fictional records. The regular builds keep Android’s secure-window protection.

| Vault | Categories | Folders |
| --- | --- | --- |
| <img src="docs/screenshots/en-vault.png" width="220" alt="Vault"> | <img src="docs/screenshots/en-categories.png" width="220" alt="Categories"> | <img src="docs/screenshots/en-folders.png" width="220" alt="Folders"> |

| Item details | Add an item | Settings |
| --- | --- | --- |
| <img src="docs/screenshots/en-item-details.png" width="220" alt="Item details"> | <img src="docs/screenshots/en-add-item.png" width="220" alt="Add an item"> | <img src="docs/screenshots/en-settings.png" width="220" alt="Settings"> |

| Authorized devices |
| --- |
| <img src="docs/screenshots/en-devices.png" width="220" alt="Authorized devices"> |

### Stack and architecture

The Android client uses Kotlin, Jetpack Compose, Room, DataStore, WorkManager, Android Keystore, and Firebase Cloud Messaging (FCM). Compose screens and the view model call repositories that manage encrypted SQLite records and synchronize ciphertext over HTTPS. The TypeScript Cloudflare Worker provides account, device, sync, and security-event APIs backed by D1. See [architecture](docs/ARCHITECTURE.md), the [security model](docs/SECURITY_MODEL.md), and the [API contract](shared/contracts/api-contracts.md).

### Security, backup, and recovery

The Master Password is never sent to the server. Argon2id derives key material locally, HKDF-SHA-256 separates the wrapping and record keys, and AES-256-GCM protects the randomly generated vault key and record contents. Vault data is end-to-end encrypted and the backend cannot decrypt it. The Worker still handles account and device metadata, sync metadata, and security events. The account password and Master Password serve separate purposes. Android Keystore protects device-bound keys. This project has no documented independent audit or certification.

Android system backup is disabled. Sync stores encrypted records and cannot recover a lost Master Password. Keep a working unlock or recovery method and an eligible trusted device where available. Losing the Master Password without a valid recovery method or usable trusted device can mean permanent data loss. An offline-only vault has no server copy.

### Android development and Firebase

Use JDK 17 or newer, the checked-in Gradle wrapper, and Android SDK Platform 36 with Android SDK Build Tools. The app supports Android 10 (API 29) and later. Set the SDK location in Android Studio or through `ANDROID_HOME`.

In your own Firebase project, add an Android app with package ID `ir.alexproject.passander`. Download `google-services.json` into `app/`. The [example](app/google-services.json.example) documents the shape and can be copied into place for a compile-only build. Live FCM requires your real Firebase Android configuration. Keep Firebase service-account JSON and private keys out of the app and version control. [Firebase Android setup](https://firebase.google.com/docs/android/setup)

For cloud sync, set `PASSANDER_API_BASE_URL` in the Gradle process environment to your Worker’s HTTPS origin. The default uses a reserved placeholder host. For offline development, pick **Start Offline-Only Vault**. If the `com.google.devtools.ksp` plugin at the pinned version cannot be resolved, set `PASSANDER_PLUGIN_MAVEN_REPOSITORY` to a trusted Maven mirror or a local Maven repository containing the pinned artifacts.

```sh
./gradlew --no-configuration-cache :app:assembleDebug :app:testDebugUnitTest
./gradlew --no-configuration-cache :app:connectedDebugAndroidTest
```

On Windows use `.\gradlew.bat` in place of `./gradlew`. The debug APK is written to `app/build/outputs/apk/debug/`. The connected test task needs a device or emulator. For a signed release build, use `:app:assembleRelease` with your own `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` in the process environment.

### Cloudflare Workers, D1, and tests

Use Node.js 22.18+ and npm. From `workers/`, run `npm ci` and `npm test`. Copy `wrangler.toml.example` to `wrangler.toml`. Set a Worker name and fill in the D1 database name and ID returned by `npx wrangler d1 create passander-vault` after `npx wrangler login`. Keep the `DB` binding and `../database/migrations` path. Apply migrations in order through Wrangler.

```sh
npx wrangler d1 migrations apply DB --local
npm run dev
# For the intended deployment database, after reviewing the target:
npx wrangler d1 migrations apply DB --remote
npm run deploy
```

For deployment, set `ENVIRONMENT` to `production` and set `JWT_SIGNING_SECRET` and `TOTP_ENCRYPTION_KEY` to separate random values of at least 32 characters using `npx wrangler secret put NAME`. Use an ignored `.dev.vars` for local secrets. For push, configure `FIREBASE_PROJECT_ID`, `FIREBASE_CLIENT_EMAIL`, and `FIREBASE_PRIVATE_KEY` as Worker secrets with FCM send access. Wire up email delivery before relying on public signup. For private single-user hosting, `PERSONAL_ACCOUNT_EMAIL` limits registration to an address you control, which the current Worker treats as verified. [Wrangler D1 reference](https://developers.cloudflare.com/workers/wrangler/commands/d1/)

### Permissions, notifications, and limitations

The app uses Internet and network state for sync, camera access for QR pairing, and Android biometrics for optional unlock. Android 13 and later require notification permission to show system notifications. FCM signals contain an event ID and type, and the app opens through its normal authentication and lock flow. Authenticated event history supports catch-up. FCM can be delayed or suppressed, and offline devices may receive remote lock only after reconnecting. This repository requires your own deployment for sync and Firebase configuration for push. Download the signed Android APK from [Releases](https://github.com/alexanderson05/PassAnder-app/releases/latest).

### License and vulnerability reporting

MIT allows use, modification, and redistribution when the copyright and license notice are retained. Copyright (c) Alex Project. [MIT license](LICENSE) · [Alex Project on GitHub](https://github.com/alexanderson05). Report suspected vulnerabilities privately through [SECURITY.md](SECURITY.md).

## فارسی

<div dir="rtl">

### معرفی و امکانات

PassAnder یک مدیر گذرواژهٔ اندروید با خزانهٔ آفلاین، همگام‌سازی رمزگذاری‌شدهٔ اختیاری از طریق سرور شخصی و رابط فارسی راست‌به‌چپ و انگلیسی چپ‌به‌راست است. اطلاعات ورود، گذرواژه‌های وای‌فای، کلیدهای API، یادداشت‌های امن و کدهای بازیابی را می‌توان دسته‌بندی کرد. برنامه تولید گذرواژه، ارزیابی محلی گذرواژه‌ها، قفل خودکار، باز کردن قفل با زیست‌سنجی در دستگاه‌های سازگار، مدیریت دستگاه‌ها، جفت‌سازی دستگاه مطمئن با QR و رمز یک‌بارمصرف حساب (TOTP) دارد.

### تصاویر برنامه

این تصاویر از خود برنامهٔ اندروید در نسخهٔ آزمایشیِ مجزا و آفلاین، با رکوردهای ساختگی گرفته شده‌اند. محافظت از پنجرهٔ امن اندروید در نسخه‌های عادی فعال است.

| گاوصندوق | دسته‌بندی‌ها | پوشه‌ها |
| --- | --- | --- |
| <img src="docs/screenshots/fa-vault.png" width="220" alt="گاوصندوق"> | <img src="docs/screenshots/fa-categories.png" width="220" alt="دسته‌بندی‌ها"> | <img src="docs/screenshots/fa-folders.png" width="220" alt="پوشه‌ها"> |

| جزئیات رکورد | افزودن رکورد | تنظیمات |
| --- | --- | --- |
| <img src="docs/screenshots/fa-item-details.png" width="220" alt="جزئیات رکورد"> | <img src="docs/screenshots/fa-add-item.png" width="220" alt="افزودن رکورد"> | <img src="docs/screenshots/fa-settings.png" width="220" alt="تنظیمات"> |

| دستگاه‌های مجاز |
| --- |
| <img src="docs/screenshots/fa-devices.png" width="220" alt="دستگاه‌های مجاز"> |

### فناوری‌ها و معماری

برنامهٔ اندروید از Kotlin، Jetpack Compose، Room، DataStore، WorkManager، Android Keystore و Firebase Cloud Messaging (FCM) استفاده می‌کند. صفحه‌ها و مدل نما از طریق مخزن داده به رکوردهای رمزگذاری‌شدهٔ SQLite دسترسی دارند و متن رمز را با HTTPS همگام می‌کنند. Cloudflare Worker با TypeScript نوشته شده است و APIهای حساب، دستگاه، همگام‌سازی و رویدادهای امنیتی را با پایگاه دادهٔ D1 ارائه می‌دهد. [معماری](docs/ARCHITECTURE.md)، [مدل امنیتی](docs/SECURITY_MODEL.md) و [قرارداد API](shared/contracts/api-contracts.md) را ببینید.

### امنیت، پشتیبان‌گیری و بازیابی

گذرواژهٔ اصلی هرگز به سرور ارسال نمی‌شود. Argon2id مواد اولیهٔ کلید را روی دستگاه مشتق می‌کند، HKDF-SHA-256 کلیدهای محافظ و رکورد را از هم جدا می‌کند و AES-256-GCM از کلید تصادفی خزانه و محتوای رکوردها محافظت می‌کند. داده‌های خزانه سرتاسری رمزگذاری می‌شوند و سرور نمی‌تواند آن‌ها را رمزگشایی کند. سرور فرادادهٔ حساب، دستگاه و همگام‌سازی و رویدادهای امنیتی را پردازش می‌کند. گذرواژهٔ حساب و گذرواژهٔ اصلی نقش‌های جداگانه دارند. Android Keystore از کلیدهای وابسته به دستگاه محافظت می‌کند. ممیزی مستقل یا گواهی رسمی برای این پروژه مستند نشده است.

پشتیبان‌گیری سیستمی اندروید غیرفعال است. همگام‌سازی رکوردهای رمزگذاری‌شده را نگه می‌دارد و گذرواژهٔ اصلی فراموش‌شده را بازیابی نمی‌کند. در صورت امکان، یک روش معتبر باز کردن قفل یا بازیابی و یک دستگاه مطمئنِ قابل استفاده در اختیار داشته باشید. از دست دادن گذرواژهٔ اصلی بدون روش بازیابی معتبر یا دستگاه مطمئنِ قابل استفاده ممکن است به از دست رفتن دائمی داده‌ها بینجامد. خزانهٔ صرفاً آفلاین نسخه‌ای روی سرور ندارد.

### توسعهٔ اندروید و Firebase

به JDK نسخهٔ ۱۷ یا بالاتر، Gradle Wrapper همین مخزن، سکوی SDK اندروید ۳۶ و ابزارهای ساخت SDK نیاز دارید. برنامه روی اندروید ۱۰ (API 29) و جدیدتر اجرا می‌شود. مسیر SDK را در Android Studio یا با `ANDROID_HOME` مشخص کنید.

در پروژهٔ Firebase خود، یک برنامهٔ اندروید با شناسهٔ `ir.alexproject.passander` ثبت و فایل `google-services.json` را در `app/` قرار دهید. [فایل نمونه](app/google-services.json.example) ساختار فایل را نشان می‌دهد و برای بررسی ساخت می‌توان آن را با نام اصلی کپی کرد. ارسال واقعی پیام به پیکربندی پروژهٔ Firebase خودتان نیاز دارد. فایل حساب سرویس و کلید خصوصی را خارج از برنامه و مخزن نگه دارید. [راهنمای راه‌اندازی Firebase](https://firebase.google.com/docs/android/setup)

برای همگام‌سازی، نشانی پایهٔ HTTPS مربوط به Worker خود را از طریق متغیر محیطی `PASSANDER_API_BASE_URL` به Gradle بدهید. مقدار پیش‌فرض یک نشانی رزروشدهٔ نمونه است. برای توسعهٔ آفلاین، گزینهٔ «شروع خزانهٔ صرفاً آفلاین» را انتخاب کنید. اگر نسخهٔ مشخص‌شدهٔ افزونهٔ `com.google.devtools.ksp` دریافت نشد، `PASSANDER_PLUGIN_MAVEN_REPOSITORY` را روی یک آینهٔ معتبر Maven یا مخزن Maven محلی حاوی همان نسخه تنظیم کنید.

```sh
./gradlew --no-configuration-cache :app:assembleDebug :app:testDebugUnitTest
./gradlew --no-configuration-cache :app:connectedDebugAndroidTest
```

در ویندوز، به‌جای `./gradlew` از `.\gradlew.bat` استفاده کنید. APK توسعه در `app/build/outputs/apk/debug/` ساخته می‌شود. آزمون متصل به دستگاه یا شبیه‌ساز نیاز دارد. برای ساخت نسخهٔ امضاشده، وظیفهٔ `:app:assembleRelease` را با متغیرهای محیطی `KEYSTORE_PATH`، `STORE_PASSWORD`، `KEY_ALIAS` و `KEY_PASSWORD` مربوط به کلید خود اجرا کنید.

### Cloudflare Workers، پایگاه D1 و آزمون‌ها

از Node.js نسخهٔ ۲۲٫۱۸ یا بالاتر و npm استفاده کنید. در `workers/`، فرمان‌های `npm ci` و `npm test` را اجرا کنید. فایل `wrangler.toml.example` را با نام `wrangler.toml` کپی کنید. پس از `npx wrangler login`، نام Worker و نام و شناسهٔ پایگاه را با خروجی `npx wrangler d1 create passander-vault` تنظیم کنید. اتصال `DB` و مسیر `../database/migrations` را حفظ و مهاجرت‌ها را به‌ترتیب با Wrangler اعمال کنید.

```sh
npx wrangler d1 migrations apply DB --local
npm run dev
npx wrangler d1 migrations apply DB --remote
npm run deploy
```

قبل از اجرای مهاجرت راه‌دور، مقصد را بررسی کنید. برای استقرار، `ENVIRONMENT` را روی `production` بگذارید و با `npx wrangler secret put NAME` مقادیر تصادفی و جداگانهٔ حداقل ۳۲ نویسه‌ای برای `JWT_SIGNING_SECRET` و `TOTP_ENCRYPTION_KEY` ثبت کنید. برای رازهای محلی از `.dev.vars` خارج از مخزن استفاده کنید. برای اعلان‌ها، `FIREBASE_PROJECT_ID`، `FIREBASE_CLIENT_EMAIL` و `FIREBASE_PRIVATE_KEY` را با دسترسی ارسال FCM در بخش رازهای Worker ثبت کنید. پیش از ثبت‌نام عمومی، ارسال ایمیل را راه‌اندازی کنید. برای استقرار شخصی، `PERSONAL_ACCOUNT_EMAIL` ثبت‌نام را به نشانی تحت اختیار شما محدود می‌کند و Worker فعلی آن نشانی را تأییدشده در نظر می‌گیرد. [راهنمای D1 در Wrangler](https://developers.cloudflare.com/workers/wrangler/commands/d1/)

### مجوزهای اندروید، اعلان‌ها و محدودیت‌ها

برنامه از اینترنت و وضعیت شبکه برای همگام‌سازی، دوربین برای QR و زیست‌سنجی برای باز کردن اختیاری قفل استفاده می‌کند. در اندروید ۱۳ و بالاتر، نمایش اعلان سیستمی مجوز می‌خواهد. پیام FCM شناسه و نوع رویداد را می‌فرستد و برنامه از مسیر معمول احراز هویت و قفل باز می‌شود. تاریخچهٔ رویداد پس از ورود قابل بازیابی است. FCM ممکن است با تأخیر برسد یا نمایش داده نشود. قفل راه‌دور دستگاه آفلاین ممکن است تا اتصال بعدی اعمال نشود. همگام‌سازی به استقرار شخصی و اعلان‌ها به تنظیم Firebase نیاز دارند. نسخهٔ امضاشدهٔ اندروید را از [بخش انتشارها](https://github.com/alexanderson05/PassAnder-app/releases/latest) دریافت کنید.

### مجوز و گزارش آسیب‌پذیری

مجوز MIT اجازهٔ استفاده، تغییر و بازتوزیع را با حفظ اخطار حق نشر و متن مجوز می‌دهد. صاحب حق نشر Alex Project است. [متن مجوز MIT](LICENSE) · [Alex Project در GitHub](https://github.com/alexanderson05). برای گزارش محرمانهٔ آسیب‌پذیری، [راهنمای امنیت](SECURITY.md) را ببینید.

</div>
