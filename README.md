# DuoControl

تطبيق أندرويد للتحكّم بجهازك الثاني عن بُعد عبر الإنترنت (P2P / WebRTC) — تشوف شاشة
الجهاز الثاني وتتحكّم فيه نقر/سحب، زي فكرة RustDesk لكن بين موبايلين.

A lightweight Android app to remote-control your own second phone over the
internet. You see the other phone's screen and drive it with taps and swipes.

---

## ⬇️ تنزيل الـAPK / Download the APK

كل push على `main` يبني APK تلقائياً وينشره هنا:

**Releases → `latest` → `DuoControl.apk`**
`https://github.com/<user>/<repo>/releases/latest`

أو من تبويب **Actions** → آخر تشغيل → **Artifacts → DuoControl-apk**.

ثبّت نفس الـAPK على **الموبايلين**.

---

## كيف يعمل / How it works

- جهاز **host** (اللي بدك تتحكم فيه): يشارك شاشته (`MediaProjection`) ويستقبل
  النقر/السحب وينفّذها عبر **خدمة إمكانية الوصول (Accessibility)**.
- جهاز **controller** (اللي بتتحكم منه): يشوف الشاشة ويرسل اللمس.
- الاتصال **مباشر P2P** عبر WebRTC. سيرفر الـsignaling يُستخدم فقط لتبادل
  المصافحة الأولى (لا يمر الفيديو من خلاله). STUN/TURN للعبور خلف الـNAT.

> **موافقة لمرة واحدة:** على جهاز الـhost تفعّل إمكانية الوصول مرة، وتوافق على
> التقاط الشاشة. هذا إعداد أجهزتك أنت — مو تجسّس على حدا.

---

## التشغيل / Setup

### 1) انشر سيرفر الـsignaling (مرة واحدة)

مجلد [`server/`](server/) فيه سيرفر صغير. أسهل طريقة مجانية:

1. ادخل [render.com](https://render.com) → **New → Blueprint** → اختر هذا الريبو
   (فيه [`server/render.yaml`](server/render.yaml)).
2. رح يعطيك رابط مثل `https://duocontrol-signal.onrender.com`.
3. في التطبيق، حقل **السيرفر** اكتبه كـ `wss://duocontrol-signal.onrender.com`.

تشغيل محلي للتجربة على نفس الشبكة:
```bash
cd server && npm install && npm start   # ws://<ip-الكمبيوتر>:8080
```

### 2) الاستخدام

1. على **الموبايلين**: افتح التطبيق، اكتب **نفس رمز الغرفة** (أي كلمة) ونفس عنوان
   السيرفر.
2. على الجهاز الثاني (اللي بدك تتحكم فيه): اضغط **«اسمح بالتحكم بهذا الجهاز»** →
   فعّل DuoControl من إعدادات إمكانية الوصول (مرة واحدة) → ارجع واضغط الزر ثانية →
   وافق على التقاط الشاشة.
3. على جهازك: اضغط **«تحكّم بجهاز آخر»**. رح تظهر شاشة الجهاز الثاني وتتحكم فيها.
4. تفتح أي تطبيق على الجهاز الثاني بالنقر على أيقونته. أزرار **رجوع/هوم/المهام**
   تحت.

---

## الحدود المعروفة / Known limits (بصراحة)

- **الشاشة المقفلة / وضع السكون:** أندرويد يوقف التقاط الشاشة لما تنطفئ الشاشة.
  ما في طريقة لتجاوزها بدون روت أو جهاز سيستم. يشتغل والشاشة شغّالة.
- **بدون صلاحيات إطلاقاً:** غير ممكن تقنياً — التحكم يتطلب إمكانية الوصول،
  والشاشة تتطلب موافقة `MediaProjection`. الموافقة لمرة واحدة فقط.
- **TURN المجاني** (OpenRelay) قد يكون غير مستقر؛ للأفضل استخدم TURN خاص فيك
  (مثلاً coturn أو حساب metered.ca) من إعداد TURN المتقدّم بالتطبيق.
- الدوران/تغيير الاتجاه على جهاز الـhost قد يحتاج إعادة اتصال.

---

## البناء محلياً / Build locally

يتطلب Android Studio (JDK 17 + Android SDK 34):
```bash
./gradlew assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

## البنية / Project layout

```
app/        تطبيق أندرويد (Kotlin + Jetpack Compose + WebRTC)
server/     سيرفر signaling (Node.js + ws)
.github/    GitHub Actions يبني الـAPK وينشره Release
```

## ترخيص / License

MIT. للاستخدام على أجهزتك أنت أو بموافقة صاحب الجهاز الصريحة.
