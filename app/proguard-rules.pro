# R8 / ProGuard rules for xRSATUx Schedule

# Keep stack trace line numbers and source file names for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Android components (Activities, Services, Receivers, Providers, Application)
-keep public class * extends android.app.Application
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider

# App Widgets & RemoteViewsService
-keep public class * extends android.appwidget.AppWidgetProvider {
    public <init>();
    public void on*(...);
}
-keep public class * extends android.widget.RemoteViewsService {
    public <init>();
    public android.widget.RemoteViewsService$RemoteViewsFactory onGetViewFactory(android.content.Intent);
}
-keep public class * implements android.widget.RemoteViewsService$RemoteViewsFactory {
    *;
}

# Quick Settings TileService
-keep public class * extends android.service.quicksettings.TileService {
    public <init>();
    public void on*(...);
}
-keep public class com.university.schedule.notification.LessonTileService { *; }

# v3.5 components (Onboarding, Updater, Subject Hub, Liquid Glass Presets)
-keep public class com.university.schedule.ui.activity.OnboardingActivity { *; }
-keep public class com.university.schedule.util.AppUpdateManager { *; }
-keep public class com.university.schedule.util.AppUpdateManager$* { *; }
-keep public class com.university.schedule.ui.dialog.SubjectHubDialog { *; }
-keep public class com.university.schedule.ui.dialog.SubjectHubDialog$* { *; }
-keep public class com.university.schedule.ui.dialog.UpdateAvailableDialog { *; }
-keep public class com.university.schedule.ui.dialog.UpdateAvailableDialog$* { *; }
-keep public class com.university.schedule.ui.glass.GlassPreset { *; }
-keep public class com.university.schedule.ui.glass.GlassPreset$* { *; }
-keep public class com.university.schedule.util.SubjectLinksManager$* { *; }

# v3.6 components (Session & Exams)
-keep public class com.university.schedule.model.ExamItem { *; }
-keep public class com.university.schedule.data.db.ExamDao { *; }
-keep public class com.university.schedule.data.ExamParser { *; }
-keep public class com.university.schedule.data.ExamParser$* { *; }
-keep public class com.university.schedule.ui.dialog.SessionScheduleDialog { *; }
-keep public class com.university.schedule.ui.dialog.SessionScheduleDialog$* { *; }
-keep public class com.university.schedule.notification.ScheduleChangeFormatter$ExamChange { *; }

# WorkManager workers instantiated via reflection
-keep public class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep public class * extends androidx.work.Worker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Custom Views inflated from XML layouts
-keep public class com.university.schedule.ui.glass.AmbientBackdropView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep public class com.university.schedule.ui.view.CircularProgressRingView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep public class com.university.schedule.ui.view.WeekGridView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keepclassmembers class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
    public void set*(***);
    public *** get*();
}

# Model / JSON / reflection-safe classes
-keep class com.university.schedule.model.** { *; }
-keep class com.university.schedule.util.BackupManager$* { *; }

# OkHttp3 & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# org.xml.sax / javax.xml used by LiteXlsxReader
-dontwarn javax.xml.**
-dontwarn org.xml.sax.**
