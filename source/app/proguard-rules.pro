# NativeBridge 由 Rust 通过固定 JNI 符号名调用，必须保留类名与方法名
-keep class com.nyapic.core.data.NativeBridge { *; }

# Rhino 通过反射调用插件 api 的公开方法，必须保留方法名与签名
-keep class com.nyapic.core.data.PluginApi { *; }

# Rhino JS 引擎内部使用反射/动态属性，保留其类避免 release 混淆导致插件运行失败
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn java.beans.**

# kotlinx.serialization 模型与生成的 serializer
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault,Signature,InnerClasses,EnclosingMethod
-keep @kotlinx.serialization.Serializable class * { *; }
-keep class **$$serializer { *; }
-keepclassmembers class **$$serializer {
    kotlinx.serialization.KSerializer serializer(...);
}
