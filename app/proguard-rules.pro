# R8 применяется только к release. Точечно сохраняем kotlinx.serialization-модели.
-keepattributes *Annotation*,InnerClasses,Signature,Exceptions
-keep,allowobfuscation @kotlinx.serialization.Serializable class ru.kartaopasnosti.** { *; }
-keep,allowobfuscation,includedescriptorclasses class ru.kartaopasnosti.**.*$$serializer { *; }
-keepclassmembers class ru.kartaopasnosti.**.* {
    public static ** serializer(...);
}
# JSONL статистики и модели истории/справочников не переименовывать.
-keep,allowobfuscation class ru.kartaopasnosti.ui.statistics.StatisticsRecord { *; }
# WorkManager создаёт воркер по имени через рефлексию.
-keep class ru.kartaopasnosti.ui.updates.ReleaseNotificationWorker { *; }
# FIX-MAP-RETURN: runtime-поля таймера должны оставаться в mapping для аудита возврата.
-keepclassmembers,allowobfuscation class ru.kartaopasnosti.ui.alerts.PipelineConstants {
    public static final long MAP_IDLE_RETURN_MILLIS;
    public static final long MAP_RETURN_ANIMATION_MILLIS;
}
