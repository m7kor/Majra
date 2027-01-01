# مَجْرَى (Majra) ⚡ — استوديو تحميل الوسائط

![Majra](assets/banner.png)

> **استوديو تحميل وسائط عربي بالكامل: YouTube · TikTok · Instagram · X — لواجهة حديثة على Windows وLinux (Debian/Ubuntu) وAndroid، مع إضافات رسمية لـ Chrome وFirefox.**

![Version](https://img.shields.io/badge/version-3.9.3-crimson.svg)
![Platform](https://img.shields.io/badge/platform-Windows%20%7C%20Linux%20%7C%20Android-blue.svg)
![Python](https://img.shields.io/badge/python-3.10%2B-green.svg)
![Engine](https://img.shields.io/badge/yt--dlp-self--updating-ffb454.svg)
![License](https://img.shields.io/badge/license-MIT-purple.svg)

---

## جدول المحتويات

- [ما الجديد في v3.9.0](#ما-الجديد-في-v390)
- [المميزات](#المميزات)
- [التثبيت](#التثبيت)
- [استخدام سريع](#استخدام-سريع)
- [إضافات المتصفح](#إضافات-المتصفح)
- [محرك التحميل والتحديثات الدورية](#محرك-التحميل-والتحديثات-الدورية)
- [الأمان والخصوصية](#الأمان-والخصوصية)
- [البناء من المصدر](#البناء-من-المصدر)
- [الإصدارات والتوقيع](#الإصدارات-والتوقيع)
- [CI / GitHub Actions](#ci--github-actions)
- [هيكل المشروع](#هيكل-المشروع)
- [استكشاف الأخطاء](#استكشاف-الأخطاء)
- [الترخيص](#الترخيص)

---

## ما الجديد في v3.9.3

- **إشعار تحديث داخل التطبيق بضغطة واحدة**: عند توفر إصدار موقّع جديد يظهر إشعار بارز داخل التطبيق (شريط سفلي بتصميم متوهج) يوضح الإصدار الجديد؛ بالضغط على **«تحديث الآن»** ينزّل التطبيق التحديث ويتحقق من التوقيع والبصمة ويعيد تشغيل نفسه تلقائيًا — بدون فتح GitHub أو أي موقع أو نسخ روابط.
- **لا تثبيت صامت بعد الآن**: الفحص الخلفي (بعد 20 ثانية ثم كل 30 دقيقة) يكتشف التحديث ويُرسله فورًا إلى الواجهة عبر SSE؛ التثبيت لا يبدأ إلا بضغط المستخدم (مع إمكانية «لاحقًا»).
- شريط تقدّم مباشر داخل الإشعار (نسبة التنزيل، ثم «اكتمل التحديث! جاري إعادة التشغيل…») وإعادة محاولة عند الفشل.
- زر «فحص التحديث» من الإعدادات يعرض نفس الإشعار، وبدون أي روابط خارجية.
- تحديث README بشرح آلية الإشعار والتحديث.

## ما الجديد في v3.9.2

- **توافق TikTok / Reels / Shorts**: مقاطع MP4 أصبحت تُنتج افتراضيًا بمواصفات مقبولة للرفع: `H.264 + yuv420p`، صوت `AAC` ستيريو، بدون مسارات غلاف مدمجة (`attached_pic`) أو مسارات بيانات/ترجمة، مع `faststart`. إن كان الفيديو متوافقًا مسبقًا فلا يُعاد ترميزه (نسخ سريع).
- زر في الإعدادات للتحكم: «توافق MP4 لمنصات التواصل» (مفعّل افتراضيًا).
- إضافة قسم في الـ README لسبب رفض TikTok للمقاطع المستخرجة من إنستغرام وكيفية حلّها.

## ما الجديد في v3.9.1

- **إصلاح تحقق يوتيوب (Bot Check)**: تحديث المحرك المدمج إلى **yt-dlp 2026.12.12** + إعادة محاولة تلقائية بعدة عملاء YouTube (`android_vr` / `tv` / `web_safari` / `ios` / `mweb`) + رسائل عربية واضحة.
- **كوكيز YouTube / Instagram من الإعدادات**: اختيار المتصفح (Edge / Chrome / Firefox / Brave...) لقراءة الكوكيز تلقائيًا، أو استيراد ملف `cookies.txt` بصيغة Netscape، مع حذف آمن من الواجهة.
- **تحديث المحرك الذكي**: يتحقق الآن من `requires_python` قبل تفعيل أي إصدار جديد من yt-dlp (يمنع كسر نسخ Python القديمة) ويكتب شرط Python داخل حزمة المحرك.
- **إصلاح نسخة Linux**: حزمة `.deb` تُبنى بضغط `xz` المتوافق مع كل إصدارات dpkg، تشغيل موثوق للنافذة عبر Chromium/Chrome/Edge/Firefox أو `xdg-open` مع تسجيل أخطاء التشغيل في `~/.local/share/majra/crash.log`، واختبار تثبيت فعلي للحزمة على **Debian 12** داخل CI.
- **إضافات المتصفح v1.1.0**: تحليل تلقائي لصفحة الفيديو عند فتح الإضافة، اختيار صيغة الصوت، زر «فتح تطبيق مَجْرَى»، طلب صلاحية localhost في Firefox تلقائيًا، إعلان عدم جمع بيانات (`data_collection_permissions`) وتحقّق أدق من الروابط.
- **إصلاحات ترقيعية**: استخدام FFmpeg المدمج في نسخة Windows أثناء القص/الدمج بدل الاعتماد على PATH، وإزالة تعطيل التحقق من شهادات TLS في Android، وعدم تفعيل محرك محفوظ لا يدعم نسخة Python الحالية.
- **التحقق من التحديث التلقائي**: تم اختبار جلب وتنزيل إصدار حقيقي موقّع عبر `fetch_update_info` + `_run_download_update` ومنع أي إصدار غير موقّع.

## ما الجديد في v3.9.0

### 1) واجهة جديدة بالكامل — Majra Studio
- **تصميم جديد للويب (Windows + Linux)**: خلفية أوبسيديان مع توهجات شفقية، بطاقات زجاجية، شريط إحصاءات حي، رسم سرعة لحظي، وتخطيط متجاوب بالكامل للجوال والحاسوب.
- **لوحة تحليل غنية**: اختيار الجودة، نمط التحميل (فيديو+صوت / فيديو / صوت)، صيغ الصوت، الحاوية، الترجمة، القص الدقيق، الوسوم والغلاف، واسم الملف مع تلخيص فوري.
- **تجربة أسرع**: التصاق ذكي من الحافظة، تحميل دفعي لعدة روابط، تحديث لحظي عبر SSE، اختصارات لوحة المفاتيح.
- **إعدادات مقسّمة**: الحفظ والسرعة، الإشعارات، التحديثات والأمان، محرك yt-dlp، الفحص المسبق، إضافة المتصفح، ومنطقة الخطر.
- **هوية Android محدّثة**: لوحة ألوان أوبسيديان/مرجاني جديدة، تدرجات لونية للشعار وشريط التقدم والرسم البياني، خلفية متدرجة، وحقول إعدادات أحدث.

### 2) محرك تحميل يتحدّث ذاتيًا
- تحديث دوري (يوميًا) لـ **yt-dlp** من PyPI مع التحقق من **SHA-256** الرسمي، واستخراج آمن، وتفعيل تلقائي عند إعادة التشغيل.
- زر تحديث يدوي + حالة المحرك وآخر فحص + سجل **فحص مسبق** (FFmpeg / ffprobe / Node.js / yt-dlp / المساحة / صلاحيات الحفظ).
- Android: فحص دوري لتحديث yt-dlp كل 24 ساعة، واستئناف الملفات الجزئية `.part` بعد مهلة Android 15 بدل حذفها.

### 3) إضافات المتصفح (Chrome + Firefox)
- إضافة Manifest V3 لجوجل كروم/إيدج وفايرفوكس.
- ربط آمن برمز **Pairing Key** منفصل عن رمز جلسة التطبيق.
- تحليل الفيديو داخل النافذة المنبثقة، اختيار الجودة/الصوت فقط، وقائمة سياق «إرسال إلى مَجْرَى».

### 4) نسخة Linux رسمية
- حزمة `.deb` تُبنى تلقائيًا عبر GitHub Actions (Debian 12 / Ubuntu 22.04+).
- ملف Desktop وأيقونة وتكامل مع قائمة التطبيقات.

### 5) صلابة أمنية
- تحديثات Windows/Android موقّعة بـ Ed25519 (`manifest.json` + `.sig`).
- إضافة رمز جلسة لكل طلبات التعديل + CORS محصور بأصول الإضافات.
- حماية SSRF/تحويلات/DNS، طابور أندرويد دائم، واستثناء الكوكيز من النسخ الاحتياطي.
- **v3.9.0** هي أول نسخة تُنشر ببيانات تحديث موقّعة تلقائيًا عبر CI.

---

## المميزات

| المجال | التفاصيل |
| --- | --- |
| **المنصات** | YouTube · TikTok · Instagram · X (Twitter) — وبإعداد «كل المنصات» في Android تُفعّل أكثر من 1700 موقع عبر yt-dlp |
| **الجودات** | حتى 8K / 4K / 60fps، مع تفضيل H.264/AAC المتوافق لملفات MP4 |
| **الصوت** | MP3 (320/192) · M4A · Opus · FLAC · WAV |
| **الحاويات** | MP4 · MKV · WebM |
| **المعالجة** | دمج عبر FFmpeg، قص دقيق بحدود الإطار، ترجمة عربية/إنجليزية (مدمجة أو SRT) |
| **الإضافات** | غلاف مدمج، وسوم وبيانات، SponsorBlock وSplit Chapters في Android |
| **الإدارة** | طابور تنزيل، حد سرعة، عدد تحميلات متزامنة، إلغاء، سجل/مكتبة مع بحث وفلاتر |
| **الاستئناف** | Windows: استكمال `continuedl`، Android: طابور دائم واستكمال `.part` بعد المقاطعة |
| **التشخيص** | فحص مسبق من الإعدادات + إشعارات اكتمال سطح المكتب/النظام |
| **الخصوصية** | كل المعالجة محليًا؛ لا حسابات ولا تتبّع ولا خدمات وسيطة |

---

## التثبيت

### Windows
1. نزّل أحدث `Majra-vX.Y.Z-Windows-x64.exe` من [صفحة الإصدارات](https://github.com/m7kor/Majra/releases).
2. شغّل الملف مباشرة — FFmpeg وffprobe مدمجان داخل النسخة التنفيذية.
3. يُفضّل وجود **Node.js** على الجهاز لتحسين تجاوز تحديات YouTube (اختياري لكن موصى به).

> التحديث داخل التطبيق لا يعرض/يثبّت إلا الإصدارات التي تحمل **بيانًا موقّعًا** بمفتاح مَجْرَى المضمّن في التطبيق؛ يظهر إشعار داخل البرنامج وبالضغط على «تحديث الآن» يتم كل شيء تلقائيًا.

### Linux — Debian / Ubuntu
نزّل `majra-vX.Y.Z_amd64.deb` من [صفحة الإصدارات](https://github.com/m7kor/Majra/releases) ثم:
```bash
sudo apt install ./majra_3.9.1_amd64.deb
```
أو عبر `sudo dpkg -i` ثم `sudo apt -f install` لحل الاعتماديات.

- المتطلبات: `ffmpeg` و`xdg-utils` (تثبّتها الحزمة)، ويُنصح بـ `chromium` (أو Chrome/Edge) لتشغيل نافذة التطبيق المستقلة، و`nodejs` لمحرك JavaScript في YouTube.
- التشغيل من قائمة التطبيقات باسم **مَجْرَى** أو من الطرفية: `majra`.
- بيانات التطبيق: `~/.local/share/majra`.

### Android
نزّل ملف APK المناسب من [صفحة الإصدارات](https://github.com/m7kor/Majra/releases):
- `arm64-v8a` (الأغلب للأجهزة الحديثة) · `armeabi-v7a` · `x86_64` · `x86` · `universal`.
- يتطلب Android 7.0+ (minSdk 24) وتم استهداف Android 15 (targetSdk 35).
- فعّل «تثبيت من مصادر غير معروفة» عند طلب النظام.

### إضافات المتصفح
- **Chrome / Edge**: من [صفحة الإصدارات](https://github.com/m7kor/Majra/releases) نزّل `majra-chrome-extension.zip` وفُكّ الضغط، ثم `chrome://extensions` ← «وضع المطور» ← «تحميل غير مضغوط» واختر المجلد. أو حمّل مجلد `extensions/chrome/` مباشرة من المستودع.
- **Firefox**: من `about:debugging#/runtime/this-firefox` ← «تحميل إضافة مؤقتة» واختر ملف `manifest.json` داخل `extensions/firefox/`، أو استخدم `majra-firefox-extension.zip` بعد فك الضغط. للنشر الدائم على addons.mozilla.org استخدم الحزمة الموقّعة.
- بعد التثبيت افتح **إعدادات مَجْرَى ← إضافة المتصفح**، انسخ «عنوان الخادم» و«رمز الربط»، ثم الصقهما في نافذة الإضافة.

### تشغيل من المصدر
```bash
git clone https://github.com/m7kor/Majra.git
cd Majra
python -m pip install --require-hashes -r requirements.lock
python app.py
```
يتطلب Python 3.10+ وFFmpeg/ffprobe في PATH (وNode.js موصى به).

---

## استخدام سريع

1. الصق رابط الفيديو في المربع العلوي (أو الصق داخل النافذة وسيُلتقط تلقائيًا) واضغط **تحليل الرابط** (`Ctrl+Enter`).
2. اختر النمط والجودة/الصيغة والحاوية وأي خيارات (قص، ترجمة، غلاف...).
3. اضغط **ابدأ التحميل** — ستظهر المهمة فورًا في «قيد التنزيل» مع السرعة والوقت المتبقي.
4. بعد الاكتمال يظهر الملف في **المكتبة والسجل** مع أزرار التشغيل والمجلد والنسخ وإعادة التحليل.

- **تحميل دفعي**: ألصق عدة روابط بأسطر منفصلة — يُحلَّل الأول وتُضاف البقية تلقائيًا بعد بدء التحميل.
- **اختصارات**: `/` للانتقال إلى مربع الرابط، `Esc` لإغلاق الإعدادات/النوافذ، `Ctrl+Enter` لبدء التحليل.
- **إعدادات مفيدة**: حد السرعة، عدد التحميلات المتزامنة (1–6)، مسار الحفظ، الإشعارات، مستودع التحديث، وتحديث المحرك.
- **الفحص المسبق**: من الإعدادات يمكنك التحقق فورًا من جاهزية FFmpeg وyt-dlp والمساحة والصلاحيات.
- **كوكيز YouTube / Instagram**: عند ظهور تحقق «لست روبوتًا» افتح الإعدادات ← كوكيز YouTube واختر المتصفح المسجّل فيه دخولك (Edge/Chrome/Firefox/Brave...) ليقرأها yt-dlp تلقائيًا، أو استورد ملف `cookies.txt` بصيغة Netscape. يمكن حذف الكوكيز في أي وقت من نفس القسم.

---

## إضافات المتصفح

توجد المصادر المشتركة في `extensions/shared/` وتُنسخ تلقائيًا إلى `extensions/chrome/` و`extensions/firefox/`:

- **نافذة منبثقة (v1.1)**: تكتشف رابط الصفحة الحالية وتحلّله تلقائيًا، وتعرض العنوان والقناة والجودات، مع نمط «صوت فقط» وصيغ MP3/M4A/Opus، ثم ترسل الطلب إلى تطبيق مَجْرَى مع زر «فتح تطبيق مَجْرَى».
- **قائمة السياق**: «إرسال إلى مَجْرَى» على أي رابط/وسائط/صفحة لإرسال سريع مباشر للطابور، مع شارة ✓/! على أيقونة الإضافة.
- **الربط**: رمز ربط مستقل (`X-Majra-Pairing`) يُخزَّن في إعدادات التطبيق (`extension_key.txt`) ولا يمنح سوى صلاحيات `analyze/ping/download` فقط. في Firefox تُطلب صلاحية الوصول إلى `localhost` تلقائيًا عند الضغط على «حفظ واختبار الاتصال» من نافذة الإضافة.
- **تعديل المنفذ**: إن لم يكن 54321 متاحًا يختار التطبيق منفذًا آخر؛ انسخ العنوان الفعلي من الإعدادات إلى الإضافة.

بناء حزم ZIP:
```bash
python scripts/build_extensions.py --zip
# الناتج: dist/extensions/majra-chrome-extension.zip و majra-firefox-extension.zip
```

---

## محرك التحميل والتحديثات الدورية

### كيف يُحدَّث yt-dlp؟
1. يفحص التطبيق PyPI مرة كل 24 ساعة (`https://pypi.org/pypi/yt-dlp/json`).
2. ينزّل أحدث wheel رسمي ويتحقق من **SHA-256** والحجم المنشورين على PyPI.
3. يستخرج فقط `yt_dlp/` و`yt_dlp_ejs/` مع رفض المسارات غير الآمنة وحدود للعدد والحجم.
4. يفعّل الإصدار الجديد في `active.json` — يُستخدم تلقائيًا عند إعادة تشغيل التطبيق (Windows: `%LOCALAPPDATA%\Majra\engine`، Linux: `~/.local/share/majra/engine`).
5. يمكنك التحديث الفوري من **الإعدادات ← محرك التحميل yt-dlp ← تحديث المحرك الآن**، ومتابعة الحالة والإصدار.

### Android
- يحدّث محرك `youtubedl-android` تلقائيًا كل 24 ساعة مع إعادة المحاولة دوريًا، ويمكن تحديثه يدويًا من الإعدادات.
- بعد مهلة خدمة `dataSync` في Android 15 تُحفظ المهام والملفات الجزئية وتُستأنف عند التشغيل التالي.

### نصائح لجودة التحميل
- **YouTube**: ثبّت Node.js (Windows/Linux) لتشغيل حل تحديات JS؛ إن ظهرت مشكلة تحقق حدّث المحرك من الإعدادات.
- **Instagram**: بعض المحتوى يتطلب تسجيل دخول — استخدم زر الكوكيز في Android (WebView) أو ضع `cookies.txt` بجوار التطبيق في Windows.
- **X (Twitter)**: يوجد مسار احتياطي بدون تسجيل دخول عبر fxtwitter عند فشل الاستخراج الأساسي.
- **FFmpeg**: ضروري للدمج والقص والتحويل؛ نسخة Windows التنفيذية تتضمنه، وفي Linux ثبّته من الحزمة.

---

## الأمان والخصوصية

التفاصيل الكاملة في [`SECURITY.md`](SECURITY.md)، وأبرز الضمانات:

- **تحديثات موقّعة**: Ed25519 لكل من Windows وAndroid؛ يتحقق التطبيق من التوقيع والإصدار واسم الملف والحجم وSHA-256 قبل أي تثبيت، مع رجوع تلقائي لنسخة سابقة في Windows.
- **تشفير الاتصال المحلي**: خادم Flask على `127.0.0.1` فقط، برمز جلسة عشوائي في `X-Majra-Token` لكل طلب تعديل + فحص Host/Origin.
- **إضافة المتصفح**: رمز ربط منفصل + CORS محصور على أصول الإضافات + إمكانية تدوير المفتاح.
- **مكافحة SSRF**: رفض العناوين الداخلية/الخاصة/CGNAT/link-local/metadata بعد فحص DNS لكل قفزة تحويل.
- **الخصوصية**: الكوكيز والطابور في `noBackupFilesDir` على أندرويد ومستثناة من النسخ الاحتياطي؛ لا تُرسل بيانات لأي خادم خارجي سوى المنصات وGitHub/PyPI للتحقق الرسمي.
- **سلسلة التوريد**: تبعيات Python مثبتة ببصمات Hash، Actions مثبتة على SHA، صلاحيات CI بأقل قدر، `pip-audit` وBandit وCodeQL.

---

## البناء من المصدر

### المتطلبات العامة
- Python 3.10+، FFmpeg وffprobe في PATH (للتطوير والاختبار)، Node.js (اختياري موصى به).
- لبناء Windows: PyInstaller (مثبت في `requirements.lock`).
- لبناء Android: JDK 17 + Android SDK (platform 35، build-tools 35) + Gradle 8.11.1.
- للتطوير: Playwright + Edge/Chromium لاختبار تكامل الواجهة.

### Windows
```powershell
python -m pip install --require-hashes -r requirements.lock
python app.py
# نسخة تنفيذية:
pyinstaller --clean --noconfirm Majra.spec
# الناتج: dist\Majra.exe
```
- مواصفات البناء في [`Majra.spec`](Majra.spec) (تتضمن القوالب والـ static وFFmpeg إن وُجد بجوار المشروع).

### Linux (Debian/Ubuntu)
```bash
python -m pip install --require-hashes -r requirements.lock
pyinstaller --clean --noconfirm Majra-linux.spec
bash linux/build_deb.sh 3.9.1 dist/Majra
# الناتج: dist_linux/majra_3.9.1_amd64.deb
```
- الملفات: [`Majra-linux.spec`](Majra-linux.spec) و[`linux/`](linux/).
- ملاحظة: ابنِ الحزمة على Ubuntu 22.04 أو أقدم لضمان توافق glibc مع Debian 12+.

### Android
```bash
cd android
gradle testDebugUnitTest assembleDebug
```
لإصدار Release:
```bash
export MAJRA_KEYSTORE_FILE=/path/majra-release.jks
export MAJRA_KEYSTORE_PASSWORD=...
export MAJRA_KEY_ALIAS=...
export MAJRA_KEY_PASSWORD=...
gradle assembleRelease
```
> البناء من نوع Release يرفض العمل بدون مفاتيح توقيع حقيقية — لا يوجد أي fallback إلى مفاتيح debug.

### الإضافات
```bash
python scripts/build_extensions.py --zip
```
### الاختبارات
```bash
python -m unittest discover -s tests -p "test_regressions.py" -v   # 39 اختبارًا
python tests/integration_media_ui.py                              # يحتاج Playwright + Edge/Chromium + FFmpeg
```
- اختبارات Python تغطي: الروابط وSSRF والتحويلات، توقيع التحديثات والتلاعب، تحديث المحرك والتحقق من البصمة، صلاحيات الجلسة والإضافات، حدود الطابور والقرص، ووسائط FFmpeg.
- اختبارات Android (JUnit): مدقق الروابط وعناوين IP، التحقق من توقيع البيان، تعقيم أسماء APK، المحرك وتنسيقات الاختيار.

---

## الإصدارات والتوقيع

### أسرار GitHub المطلوبة
| Secret | الاستخدام |
| --- | --- |
| `MAJRA_KEYSTORE_BASE64` | keystore أندرويد (Base64) |
| `MAJRA_KEYSTORE_PASSWORD` | كلمة سر keystore |
| `MAJRA_KEY_ALIAS` | اسم المفتاح |
| `MAJRA_KEY_PASSWORD` | كلمة سر المفتاح |
| `MAJRA_UPDATE_SIGNING_KEY` | مفتاح Ed25519 الخاص (Base64، 32 بايت) لتوقيع بيانات التحديث |

### خطوات نشر إصدار
1. حدّث رقم الإصدار في `server.py` (`CURRENT_VERSION`) و`android/app/build.gradle.kts` (`versionCode`/`versionName`) و`README.md` و`templates/index.html`.
2. تأكد من نجاح الاختبارات محليًا أو في CI.
3. أنشئ Tag وادفعه:
   ```bash
   git tag v3.9.1
   git push origin v3.9.1
   ```
4. تتولى الـ Workflows تلقائيًا:
   - بناء Windows EXE + `Majra-v3.9.1-Windows-x64.exe.manifest.json` + `.sig`.
   - بناء APK لكل معمارية + universal + بيانات موقّعة لكل ملف.
   - بناء حزمة `.deb` + بيانات موقّعة.
   - بناء ZIP لإضافتي Chrome وFirefox.
   - إنشاء GitHub Release وإرفاق جميع الملفات.

### تدوير مفاتيح التوقيع
```bash
python scripts/generate_update_key.py
```
- ضع المفتاح الخاص في `MAJRA_UPDATE_SIGNING_KEY`.
- ضع المفتاح العام في:
  - `backend/update_security.py` → `UPDATE_PUBLIC_KEY_B64`
  - `android/app/src/main/java/com/majra/app/data/UpdateVerifier.kt` → `PUBLIC_KEY_B64`
- لا ترفع المفتاح الخاص للمستودع أبدًا.

### Authenticode (اختياري — دفاع إضافي)
- اربط شهادة Authenticode في خط البناء، وثبّت بصمة SHA-1 للشهادة في `UPDATE_SIGNER_THUMBPRINTS` داخل `backend/update_security.py` أو شغّل مع `MAJRA_REQUIRE_AUTHENTICODE=1`.
- عند التثبيت تُرفض أي نسخة بتوقيع Authenticode تالف، ومع تثبيت البصمة يجب أن يطابق الموقّع الناشر المعتمد.

---

## CI / GitHub Actions

| Workflow | الملف | المهام |
| --- | --- | --- |
| Windows | `.github/workflows/windows-build.yml` | `pip-audit` + Bandit، اختبارات، PyInstaller، توقيع البيان، نشر Release |
| Android | `.github/workflows/android-build.yml` | اختبارات JUnit، بناء APK موقّع، بيانات موقّعة، نشر Release |
| Linux | `.github/workflows/linux-build.yml` | اختبارات، PyInstaller، فحص headless، بناء `.deb`، توقيع، نشر Release |
| Extensions | `.github/workflows/extensions-release.yml` | مزامنة الإضافات، التحقق من manifest، ZIP، نشر |
| CodeQL | `.github/workflows/codeql.yml` | تحليل أمني أسبوعي/عند الدفع |

- كل Actions مثبتة على commit SHA، والصلاحيات `contents: read` افتراضيًا مع `write` لمهمة النشر فقط.
- جميع ملفات الإصدار تُرفع كـ Artifacts وRelease Assets.

---

## هيكل المشروع

```text
Majra/
├── app.py                     # نقطة التشغيل (Windows/Linux): خادم محلي + نافذة تطبيق
├── server.py                  # Flask API + تحديثات + محرك + إضافة + فحص مسبق
├── backend/
│   ├── downloader.py          # محرك التحميل (yt-dlp + FFmpeg)
│   ├── update_security.py     # Ed25519 + SSRF + تحقق الملفات
│   └── engine_updater.py      # تحديث yt-dlp من PyPI
├── templates/index.html       # واجهة Majra Studio
├── static/css/majra.css       # نظام التصميم
├── static/js/app.js           # منطق الواجهة (SSE + إضافات)
├── android/                   # تطبيق Kotlin + Compose
├── extensions/
│   ├── shared/                # المصدر المشترك
│   ├── chrome/                # إضافة Chrome/Edge جاهزة
│   └── firefox/               # إضافة Firefox جاهزة
├── linux/                     # build_deb.sh + desktop + icon
├── scripts/                   # توقيع البيانات + مفاتيح + بناء الإضافات
├── tests/                     # اختبارات الانحدار والتكامل
├── requirements.txt           # اعتماديات مباشرة مثبتة
├── requirements.lock          # قفل كامل ببصمات Hash
├── Majra.spec / Majra-linux.spec
└── SECURITY.md
```

---

## استكشاف الأخطاء

| المشكلة | الحل |
| --- | --- |
| «يلزم تثبيت FFmpeg وffprobe» | ثبّت FFmpeg وأضفه إلى PATH (Windows: `winget install Gyan.FFmpeg` أو استخدم EXE الرسمي المرفق) |
| YouTube يطلب «Sign in to confirm you're not a bot» | حدّث محرك yt-dlp من الإعدادات (v3.9.1 يحاول تلقائيًا عدة عملاء YouTube)، ثم افتح الإعدادات ← كوكيز YouTube واختر متصفحك المسجّل فيه الدخول أو استورد `cookies.txt` بصيغة Netscape، وتأكد من تثبيت Node.js |
| Instagram يطلب تسجيل دخول | استخدم زر تسجيل الدخول/الكوكيز في Android، أو `cookies.txt` بجوار التطبيق |
| الإضافة لا تتصل | تأكد أن تطبيق مَجْرَى مفتوح، وأن عنوان الخادم ورمز الربط منسوخان من الإعدادات، وأن المنفذ هو المعروض |
| لا تظهر نافذة تطبيق مستقلة في Linux | ثبّت `chromium` أو Chrome/Edge؛ أو سيفتح المتصفح الافتراضي تلقائيًا |
| TikTok يرفض مقطعًا محمّلًا من Instagram | استخدم v3.9.2+ مع تفعيل «توافق MP4 لمنصات التواصل» (مفعّل افتراضيًا). للأجهزة القديمة أعد الترميز: `ffmpeg -i in.mp4 -map 0:v:0 -map 0:a:0? -c:v libx264 -pix_fmt yuv420p -c:a aac -movflags +faststart out.mp4` |
| فشل بناء Release في Android | تأكد من إعداد مفاتيح `MAJRA_KEYSTORE_*` الأربعة |
| فشل التحديث التلقائي | تأكد من وجود `MAJRA_UPDATE_SIGNING_KEY` في أسرار المستودع وأن الإصدار يحمل بيانًا موقّعًا |

---

## الترخيص

هذا المشروع مرخّص بموجب [MIT](LICENSE).

> مَجْرَى أداة تحميل للاستخدام الشخصي. احترم حقوق النشر وشروط استخدام المنصات التي تنزّل منها.
