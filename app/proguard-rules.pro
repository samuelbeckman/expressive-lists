# Keep ViewModel subclass instantiated via ViewModelProvider.
-keep class com.expressivelists.UndoState { *; }

# Keep AndroidX / Firebase / OkHttp reflection-safe defaults already covered by consumer rules.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
