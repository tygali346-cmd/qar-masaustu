# Qar Masaüstü ❄️ (Android)

Android telefonunun əsas ekranına və real ikonlarının üstünə qar yağdıran, çovğun rejimi, qar kürəyən maşın və silkələyərək qarı tökmə funksiyalı açıq kodlu tətbiq.

## Xüsusiyyətlər
- **Real Üst Qat (Overlay):** Toxunuşları bloklamadan bütün ekranın üstündən 60 FPS qar yağır.
- **İkonların Üstünə Qar Yığılması:** Accessibility xidməti ilə ana ekrandakı real ikonların və vidcetlərin yerini oxuyub onların üstünə qar toplayır.
- **Çovğun Rejimi & Qar Kürəyən:** Bildiriş panelindən (və ya tətbiqdən) bir toxunuşla güclü çovğun başladır və ya faraları yanan qar kürəyən maşını işə salır.
- **Silkələ və Tök:** Telefonu silkələyəndə ikonların üstündəki qar tökülür.
- **Quick Settings Düyməsi:** Telefonun yuxarı sürətli ayarlar panelinə "Qar Yağdır" düyməsi əlavə etmək olur.
- **Batareya Qorunması:** Ekran sönəndə qar animasiyası avtomatik dayanır.

## Android Studio olmadan APK çıxarmaq (GitHub Actions — 2 dəqiqə)
1. GitHub-da yeni bir repo yarat (məsələn, `qar-masaustu-android`).
2. Bu ZIP-in içindəki bütün faylları (`.github` qovluğu daxil olmaqla) həmin repoya yüklə (`git push` və ya GitHub web üzərindən).
3. GitHub-da **Actions** bölməsinə keç -> **Build Qar Masaustu APK** işinin bitməsini gözlə (~2 dəqiqə).
4. Yaşıl işarə çıxandan sonra həmin run-a kliklə və aşağıdakı **Artifacts** bölməsindən **`QarMasaustu-APK`** faylını endir.
5. İçindəki `QarMasaustu.apk` faylını telefonuna köçür və quraşdır!

## Telefonda Quraşdırma (Android 12–15 / Honor MagicOS)
1. APK-nı quraşdırıb tətbiqi aç.
2. **1. Ekranın Üstündə Göstər** icazəsini ver.
3. **2. İkonları Tanıma (Accessibility)** düyməsinə bas -> *Yüklənmiş tətbiqlər* -> **Qar Masaüstü — İkon Tanıma** xidmətini aç.
   - *(Qeyd: Android 13/14-də sistem "Məhdudlaşdırılmış ayar" xəbərdarlığı versə, Ayarlar > Tətbiqlər > Qar Masaüstü > yuxarı sağdakı 3 nöqtə > "Məhdudlaşdırılmış ayarlara icazə ver" seç, sonra Accessibility-ni aç.)*
4. **❄️ Qarı Başlat** düyməsinə bas və ana ekrana qayıt!
