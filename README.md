# Smart Battery Alert Pro

Kotlin + Jetpack Compose Android Studio source project. **Source only — no APK, no AAB, no compile was run here.** Open it in Android Studio and build it yourself on your own computer/phone setup.

## এটা কী করে

- চার্জ হতে হতে 100% হলে অ্যালার্ম বাজায় — ফোনের **Alarm Volume** দিয়েই বাজে, ভলিউম বাড়ানো/কমানো হয় না।
- থ্রেশহোল্ড: 100, 95, 90, 80, 70, 60, 50, 30, 20, 15, 10 + নিজের পছন্দের %।
- প্রতিটি থ্রেশহোল্ডে আলাদা: চালু/বন্ধ, নোটিফিকেশন, অ্যালার্ম, ভাইব্রেশন।
- এক চার্জিং সাইকেলে একই থ্রেশহোল্ড একবারই বাজে। চার্জার খুললে, বা লেভেল নিচে নামলে, আবার চালু হয়।

## চার্জিং এস্টিমেট — কতক্ষণে পূর্ণ হবে

চার্জার লাগানো থাকলে ড্যাশবোর্ডে একটা "Charging estimate" কার্ড দেখায়:

- **Charging speed** — সাম্প্রতিক চার্জিং রেট, যেমন 0.5 %/min। শেষ ১০ মিনিটের লেভেল স্যাম্পল থেকে রেট বের করা হয়, তাই একটা এলোমেলো রিডিং এস্টিমেট নড়াতে পারে না।
- **Full in** — ১০০% হতে আর কত মিনিট, যেমন ~12 min।
- **Ready at** — ফোনের লোকাল সময়ে কখন পূর্ণ হবে, যেমন 10:45।
- **85% in** — চালু থাকা সবচেয়ে কাছের থ্রেশহোল্ড পর্যন্ত সময় (যেমন কাস্টম 85% চালু থাকলে ~4 min)। ১০০%-ই সবচেয়ে কাছের হলে এই লাইন দেখায় না, কারণ Full in-ই সেটা।
- **Charging current** — ফোন জানালে কারেন্ট দেখায়, যেমন 1200 mA · 5.8 W। অনেক ফোন কারেন্ট জানায় না — তখন এই লাইন দেখায় না।

সবে চার্জার লাগানো হলে, বা লেভেল এখনো ১%-ও না বাড়লে, ভুল সংখ্যা না দেখিয়ে **Calculating…** দেখায় (রেট বের করতে কমপক্ষে ১% বাড়া আর ১ মিনিট লাগে)। চার্জিং না চললে এই কার্ড দেখায় না। চার্জ শেষের দিকে গতি কমে যায়, তাই আসল সময় এস্টিমেট থেকে সরতে পারে — এটা এস্টিমেট, গ্যারান্টি না। কোনো নতুন পারমিশন লাগে না, ইন্টারনেট ব্যবহার করে না।

## লক স্ক্রিনে বড় অ্যালার্ম

থ্রেশহোল্ডে (যেমন ৮৫% বা ১০০%) পৌঁছালে অ্যালার্মের সাথে একটা ফুল-স্ক্রিন অ্যালার্ম স্ক্রিন খোলে — স্ক্রিন লক থাকলেও:

- বড় করে বাংলায় **"চার্জ থেকে খুলো"** আর তার নিচে আরও বড় করে ব্যাটারি % — বাংলা সংখ্যায়, যেমন **৮৫%**।
- নিচে বড় **"বন্ধ করো"** বাটন — চাপলেই অ্যালার্ম থামে। Back চাপলেও অ্যালার্ম থামে, যাতে অ্যালার্ম বাজতে থাকা অবস্থায় থামানোর রাস্তা না হারায়।
- স্ক্রিন জেগে থাকে যতক্ষণ অ্যালার্ম বাজে (ঘুমিয়ে যায় না)।

এটা কীভাবে কাজ করে: অ্যালার্ম নোটিফিকেশনে একটা full-screen intent থাকে — Android 14+ এ এর জন্য manifest-এ `USE_FULL_SCREEN_INTENT` পারমিশন লাগে, সেটা দেওয়া আছে। ফোনের সেটিংসে এটা বন্ধ থাকলে (Android 14+ এ ইউজার বন্ধ করতে পারে) ফুল-স্ক্রিন না খুলে high-priority heads-up নোটিফিকেশন আসবে — সেটাতে চাপ দিলেও একই অ্যালার্ম স্ক্রিন খুলবে। Advanced Setup-এর ৬ নম্বর ধাপে এটার নির্দেশনা আছে।

## দুইটা মোড

| মোড | মানে |
|---|---|
| **Background OFF** | সম্পূর্ণ ম্যানুয়াল। অ্যাপ খোলা থাকলেই শুধু Check Now কাজ করে। বন্ধ থাকলে কোনো অটো অ্যালার্মের প্রতিশ্রুতি নেই। |
| **Smart Event Mode** | অটোমেটিক। সিস্টেমের ব্যাটারি ইভেন্ট শুনে চলে — কোনো ক্রমাগত সার্ভিস নেই, কোনো পোলিং নেই। ঐচ্ছিক 15 মিনিটের WorkManager ব্যাকআপ চেক আছে। |

## অ্যালার্মের সত্যি কথা

- অ্যালার্ম `AudioManager.STREAM_ALARM` ব্যবহার করে। Alarm Volume কম থাকলে অ্যালার্ম আস্তে, বেশি থাকলে জোরে বাজবে — অ্যাপ ভলিউম বদলায় না, Media/Notification ভলিউম ছোঁয় না, Do Not Disturb ভাঙে না।
- অ্যালার্ম বাজার সময় শুধু তখনই একটা ছোট foreground service চলে (mediaPlayback)। Stop চাপলেই সার্ভিস নিজে বন্ধ হয়। চার্জিং চলাকালীন কোনো স্থায়ী সার্ভিস চলে না।
- **সীমা:** Xiaomi HyperOS / MIUI আর Samsung ব্যাকগ্রাউন্ড ইভেন্ট দেরি করাতে বা থামাতে পারে। Battery Optimization ছাড় দিলেও সব ইভেন্টের গ্যারান্টি নেই — Advanced Setup স্ক্রিনে আসল ধাপগুলো দেওয়া আছে।

## ভার্সন (যাচাই করা)

| জিনিস | ভার্সন |
|---|---|
| Android Gradle Plugin | 8.7.3 |
| Kotlin | 2.3.21 |
| Compose BOM | 2024.09.00 |
| Gradle wrapper | 8.9 |
| compileSdk / targetSdk | 35 |
| minSdk | 26 |
| versionCode / versionName | 1 / 0000000001 |
| DataStore Preferences | 1.3.0 |
| WorkManager | 2.12.0 |

AGP 8.7.3 + Kotlin 2.3.21 + Compose BOM 2024.09.00 একসাথে আসল প্রজেক্টে ব্যবহৃত হয়েছে; DataStore 1.3.0 আর WorkManager 2.12.0 developer.android.com-এ stable হিসেবে লেখা। **তবুও এখানে কম্পাইল চালানো হয়নি** (মালিকের নির্দেশ) — তাই Android Studio-তে প্রথম Sync/Build-ই আসল পরীক্ষা। Gradle কোনো ভার্সন নিয়ে আপত্তি করলে সেই নামটাই ঠিক করতে হবে।

## Android Studio-তে খোলার ধাপ

1. Android Studio খুলে **Open** → এই `SmartBatteryAlertPro` ফোল্ডারটা বেছে নাও।
2. Gradle Sync শেষ হতে দাও (ইন্টারনেট লাগবে — প্রথমবার dependency নামে)।
3. ফোনে USB Debugging চালু করে ফোন কানেক্ট করো, অথবা এমুলেটর চালাও।
4. **Run ▶** চাপো।

## পরীক্ষার ধাপ

1. অ্যাপ খুলে notification permission দাও।
2. **Smart Event Mode** চালু আছে দেখো।
3. চার্জার লাগাও — Dashboard-এ Charging আর % বাড়তে দেখো।
4. **Test Notification** চাপো — নোটিফিকেশন আসে কি না দেখো।
5. **Test Alarm** চাপো — Alarm Volume অনুযায়ী বাজে কি না দেখো, তারপর **Stop Alarm** চাপো — সাথে সাথে থামে কি না দেখো।
6. চার্জার খুলে আবার লাগাও — cycle reset হয়েছে কি না দেখো।
7. **Background OFF** চালু করে অ্যাপ বন্ধ করো — ব্যাকগ্রাউন্ডে কিছু চেক হয় না দেখো (শুধু Check Now কাজ করে)।
8. Xiaomi HyperOS ফোনে Advanced Setup-এর ধাপগুলো (Auto Start, No restrictions) করে আবার 4–5 নম্বর পরীক্ষা করো।
9. চার্জিং এস্টিমেট: চার্জার লাগিয়ে ২ মিনিট অপেক্ষা করো — "Charging estimate" কার্ডে Full in / Ready at আসে কি না দেখো। সবে লাগালে প্রথমে Calculating… দেখাবে, সেটাই ঠিক।
10. লক-স্ক্রিন অ্যালার্ম: কাস্টম থ্রেশহোল্ড ৮৫% চালু করে চার্জে দাও, ফোন লক করো — ৮৫% হলে লক স্ক্রিনের উপরেই বড় "চার্জ থেকে খুলো" + ৮৫% দেখায় কি না, আর "বন্ধ করো" চাপলে অ্যালার্ম থামে কি না দেখো।

## ফাইল তালিকা

```
SmartBatteryAlertPro/
├── settings.gradle.kts, build.gradle.kts, gradle.properties, README.md
├── gradle/libs.versions.toml, gradle/wrapper/gradle-wrapper.properties
└── app/
    ├── build.gradle.kts, proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/smartbattery/alert/
        │   ├── MainActivity.kt
        │   ├── AlarmActivity.kt             # লক স্ক্রিনের বড় অ্যালার্ম স্ক্রিন ("চার্জ থেকে খুলো")
        │   ├── BatteryAlertReceiver.kt      # charger connect/disconnect + boot (manifest)
        │   ├── BatteryAlertEngine.kt        # threshold fire / once-per-cycle / backup schedule
        │   ├── BatteryManagerHelper.kt      # sticky battery intent পড়া + চার্জিং কারেন্ট
        │   ├── ChargingEstimate.kt          # চার্জিং রেট থেকে Full in / Ready at এস্টিমেট
        │   ├── BengaliDigits.kt             # 85 -> "৮৫" (অ্যালার্ম স্ক্রিন + নোটিফিকেশন)
        │   ├── NotificationHelper.kt        # channel + notification + alarm notification (full-screen intent)
        │   ├── AlarmManagerHelper.kt        # STREAM_ALARM playback, ভলিউম বদলায় না
        │   ├── AlarmService.kt              # শুধু অ্যালার্ম বাজার সময়ের foreground service
        │   ├── SettingsRepository.kt        # DataStore settings + fired state
        │   ├── BatteryViewModel.kt          # dynamic ACTION_BATTERY_CHANGED receiver
        │   ├── ui/theme/ (Color, Theme, Type)
        │   ├── ui/components/BatteryRing.kt
        │   ├── ui/screens/ (Dashboard, Settings, Setup)
        │   └── workers/BatteryBackupWorker.kt   # 15 মিনিটের ঐচ্ছিক ব্যাকআপ চেক
        └── res/values/ (strings, colors, themes)
```

দুটো টেকনিক্যাল কথা, ভুল বোঝা এড়াতে:

- `ACTION_BATTERY_CHANGED` manifest receiver দিয়ে ধরা যায় না — এটা sticky broadcast, তাই ViewModel-এ dynamic receiver দিয়ে ধরা হয়েছে।
- Root / system-app হিসেবে বসানো শুধু ডকুমেন্টেশন হিসেবে README-তে আছে — অ্যাপ নিজে root নেয় না, system partition বদলায় না।

## প্রাইভেসি

কোনো ট্র্যাকিং নেই, অ্যানালিটিক্স নেই, বিজ্ঞাপন নেই, অ্যাকাউন্ট নেই, ইন্টারনেট permission-ই নেই। সব সেটিংস ফোনেই থাকে।
