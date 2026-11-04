# Reglas de conservacion para release (R8 / ProGuard) - PharmaMobil

# Conservar atributos de linea para trazas legibles en Firebase Crashlytics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# kotlinx.serialization (DTOs y serializadores generados)
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class pe.edu.upeu.pharmamobil.data.remote.dto.** { *; }
-keep,includedescriptorclasses class pe.edu.upeu.pharmamobil.domain.model.** { *; }
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class **
-keep class <1>$$serializer { *; }

# Ktor Client (OkHttp, ContentNegotiation, Auth, Logging)
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn kotlinx.atomicfu.**
-dontwarn org.slf4j.**

# Koin (Inyeccion de dependencias y ViewModels)
-keep class pe.edu.upeu.pharmamobil.di.** { *; }
-keep class * extends androidx.lifecycle.ViewModel {
    public <init>(...);
}
-keep class org.koin.** { *; }
-dontwarn org.koin.**

# SQLDelight
-keep class app.cash.sqldelight.** { *; }
-keep class pe.edu.upeu.pharmamobil.db.** { *; }
-dontwarn app.cash.sqldelight.**

# Firebase GitLive / Crashlytics / Messaging
-keep class dev.gitlive.firebase.** { *; }
-dontwarn dev.gitlive.firebase.**
