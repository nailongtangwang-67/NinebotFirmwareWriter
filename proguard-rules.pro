# R8 rules for the local Ampere Writer release build.
# The AndroidManifest instantiates these Activities by their original class name.
-keep public class * extends android.app.Activity { *; }

# VehicleModel.name() is persisted in SharedPreferences (values MZ330 /
# MZ330_FLASH). Keep enum constant names so an update does not reset the
# selected model profile.
-keepclassmembers enum * { *; }

# Resource IDs are referenced directly; let R8 inline/remove unused R fields.
-dontwarn javax.annotation.**
