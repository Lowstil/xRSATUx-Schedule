package com.university.schedule.widget;

import android.content.Context;

import com.university.schedule.notification.LessonTileService;

/**
 * Утилитный класс для одновременного обновления всех виджетов приложения
 * (основного списка расписания на день, компактного 2x1 виджета и Quick Settings Tile).
 */
public class WidgetUpdateHelper {
    public static void updateAllWidgets(Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        TodayScheduleWidgetProvider.updateAllWidgets(appCtx);
        CompactScheduleWidgetProvider.updateAllWidgets(appCtx);
        LessonTileService.requestUpdate(appCtx);
    }
}
