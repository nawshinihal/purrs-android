# Keep Socket.IO & OkHttp classes
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class io.socket.** { *; }
-keep class com.purrs.app.data.** { *; }
