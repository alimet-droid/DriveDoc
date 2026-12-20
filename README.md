# DriveDoc — Android Dosya ve Medya Yöneticisi

Google Drive, WebDAV, NAS/SMB, Dahili Depolama, USB OTG ve şifreli kasa (AES-256) destekli Android dosya yöneticisi ve medya oynatıcısı.

## APK İndir ve Kur

Bu depoya kod gönderildiğinde GitHub Actions otomatik olarak kurulabilir `DriveDoc.apk` dosyasını üretir ve **Releases** bölümünde yayınlar.

1. GitHub deposunun sağ tarafındaki **Releases** bölümüne gidin (veya doğrudan `https://github.com/<kullanici-adiniz>/<depo-adiniz>/releases/latest/download/DriveDoc.apk` bağlantısını paylaşın).
2. `DriveDoc.apk` dosyasını Android cihazınıza indirin.
3. Dosyayı açıp kurulumu onaylayın (**Bilinmeyen kaynaklardan yükleme** izni istenirse onaylayın).

## İsteğe Bağlı: Kendi Release İmza Anahtarınızla Derleme

Varsayılan olarak GitHub Actions ek bir ayar gerektirmeden hemen kurulabilir APK üretir. Kendi yükleme anahtarınızla (`release`) imzalamak isterseniz depo ayarlarından (**Settings → Secrets and variables → Actions**) şu üç secret değerini ekleyebilirsiniz:

- `KEYSTORE_BASE64`: `.jks` anahtar dosyanızın Base64 metni
- `STORE_PASSWORD`: Keystore parolası
- `KEY_PASSWORD`: `upload` alias parolası
