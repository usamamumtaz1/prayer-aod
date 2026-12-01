# Add project specific ProGuard / R8 rules here.
# Keep BroadcastReceivers and Services referenced in AndroidManifest.xml
-keep class com.prayertimes.aod.PrayerAodApp { *; }
-keep class com.prayertimes.aod.aod.AodActivity { *; }
-keep class com.prayertimes.aod.service.** { *; }
