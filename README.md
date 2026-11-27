# PharmaMobil (KMP)

Aplicación móvil multiplataforma (**Kotlin Multiplatform + Compose Multiplatform**) conectada al backend **PharmaSoft** (`PharmaBackend`), con soporte offline-first (SQLDelight), autenticación JWT segura, telemetría Firebase (Crashlytics / Messaging) y permisos nativos.

## 1. Requisitos y versiones probadas

| Herramienta | Versión |
| --- | --- |
| Java (JDK / JBR) | 21 (compilación Android JVM target 11) |
| Gradle | 9.1.0 (`gradle/wrapper/gradle-wrapper.properties`) |
| Android Gradle Plugin (AGP) | 9.0.1 |
| Kotlin | 2.4.10 |
| Compose Multiplatform | 1.11.1 |
| SQLDelight | 2.1.0 |
| Ktor Client | 2.3.11 |
| Android SDK | `minSdk 24` · `compileSdk 36` · `targetSdk 36` |
| Backend | Spring Boot 4.0.7 + Oracle Database XE 21 (`docker-compose.yml`) |

---

## 2. Configuración de firma Android (`keystore.properties`)

Para generar el paquete firmado (`.aab`) y el instalable de entrega (`.apk`), crea el almacén de claves **fuera** de la carpeta del repositorio:

```bash
keytool -genkeypair -v \
  -keystore ../claves/equipo.jks -storetype JKS \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias pharmamobil
```

En Windows (usando el JDK de Android Studio):
```powershell
& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -v `
  -keystore C:\claves\pharmamobil.jks -storetype JKS `
  -keyalg RSA -keysize 2048 -validity 10000 -alias pharmamobil
```

Luego copia `keystore.properties.example` como `keystore.properties` en la raíz del proyecto (**ignorado por `.gitignore`, nunca se sube a Git**):

```properties
storeFile=/ruta/absoluta/claves/equipo.jks
storePassword=********
keyAlias=pharmamobil
keyPassword=********
```

> Si alguien clona el repositorio sin `keystore.properties`, el proyecto sigue compilando normalmente en modo `debug` gracias a la verificación `if (f.exists())` en `androidApp/build.gradle.kts`.

---

## 3. Apuntar al backend en dispositivos reales (Red local)

Por defecto (`10.0.2.2` en Android emulador / `127.0.0.1` en simulador iOS), la app busca el backend localmente. Para probar en **dispositivos físicos reales**, agrega en `local.properties` (ignorado por Git) la IP local de la máquina donde corre `PharmaBackend`:

```properties
api.baseUrl=http://192.168.1.40:8080/api/v1/
```

También puedes pasar la variable de entorno `PHARMA_API_URL` antes de compilar, y en iOS editar `API_BASE_URL` en `iosApp/Configuration/Config.xcconfig`. Asegúrate de permitir el puerto `8080` en el firewall de red local.

---

## 4. Firebase

* Android: coloca tu archivo propio `google-services.json` dentro de `androidApp/`.
* iOS: agrega `GoogleService-Info.plist` en el proyecto Xcode (`iosApp`).

---

## 5. Compilación, builds firmados y pruebas

### Compilar y ejecutar pruebas
* Pruebas compartidas (`commonTest` / `androidHostTest`):
  ```bash
  ./gradlew :shared:testAndroidHostTest
  ```
* APK de depuración:
  ```bash
  ./gradlew :androidApp:assembleDebug
  ```

### Generar artefactos firmados de entrega (`release`)
* Android App Bundle (`.aab`):
  ```bash
  ./gradlew :androidApp:bundleRelease
  ```
* Instalable APK (`.apk`) con minificación R8 (`proguard-rules.pro`) habilitada:
  ```bash
  ./gradlew :androidApp:assembleRelease
  ```
* Verificar firma y huella SHA-256:
  ```bash
  apksigner verify --print-certs androidApp/build/outputs/apk/release/androidApp-release.apk
  ```
  En Windows:
  ```powershell
  & "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0\apksigner.bat" verify --print-certs androidApp\build\outputs\apk\release\androidApp-release.apk
  ```
* Red HTTP en pruebas locales: `androidApp/src/main/res/xml/network_security_config.xml` permite tráfico cleartext en entorno de laboratorio local.
* iOS: abrir `iosApp/iosApp.xcodeproj` en Xcode (macOS), seleccionar equipo en *Signing & Capabilities*, elegir destino *Any iOS Device* y ejecutar *Product -> Archive*. *(Limitación en entornos sin macOS o con cuenta gratuita de Apple: sin distribución ad hoc/.ipa, se entrega el proyecto compilable y evidencia documentada).*
