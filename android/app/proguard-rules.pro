# The torrent library is called back from native code by class and method name: nothing in it may be renamed or removed.
-keep class org.libtorrent4j.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

# The app's own code and the shared core are small, and serialization, the manifest and the updater find their classes by name:
# they are kept as they are. Everything else (Compose, icons, Media3, Coil) is shrunk and optimised with the rules those libraries ship.
-keep class cc.ka4alka.** { *; }

-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, *Annotation*
