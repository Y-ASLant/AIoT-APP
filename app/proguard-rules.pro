-keepattributes SourceFile,LineNumberTable

# Paho 通过 Class.forName 和无参构造函数加载日志实现与消息目录。
-keep,allowoptimization class org.eclipse.paho.client.mqttv3.logging.JSR47Logger {
    public <init>();
}
-keep,allowoptimization class org.eclipse.paho.client.mqttv3.internal.ResourceBundleCatalog {
    public <init>();
}

# NetworkModuleService 通过 META-INF/services 发现传输工厂。
-keep,allowoptimization interface org.eclipse.paho.client.mqttv3.spi.NetworkModuleFactory
-keep,allowoptimization class * implements org.eclipse.paho.client.mqttv3.spi.NetworkModuleFactory {
    public <init>();
}

# Release 不保留调试日志调用。
-assumenosideeffects class timber.log.Timber {
    public static void v(...);
    public static void d(...);
    public static void i(...);
    public static void w(...);
    public static void e(...);
    public static void wtf(...);
}
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}
