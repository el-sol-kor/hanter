# JSch loads algorithm implementations reflectively.
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn net.i2p.crypto.eddsa.**
-keep class net.i2p.crypto.eddsa.** { *; }
-dontwarn org.slf4j.**
-keep class io.noties.markwon.** { *; }
-keep class org.commonmark.** { *; }
