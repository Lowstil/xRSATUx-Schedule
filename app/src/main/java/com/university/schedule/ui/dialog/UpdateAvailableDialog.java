package com.university.schedule.ui.dialog;

import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.university.schedule.BuildConfig;
import com.university.schedule.R;
import com.university.schedule.ui.glass.GlassSurfaceHelper;
import com.university.schedule.util.AppUpdateManager;
import com.university.schedule.util.PrefsManager;

/**
 * Liquid Glass dialog presenting an available GitHub Release update with changelog,
 * APK size, and actions: Download & Install, Later, Skip Version.
 */
public final class UpdateAvailableDialog {

    private UpdateAvailableDialog() {
    }

    @Nullable
    public static AlertDialog show(
            @NonNull AppCompatActivity activity,
            @NonNull AppUpdateManager.ReleaseInfo release) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return null;
        }

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_update_available, null);
        View rootCard = view.findViewById(R.id.rootUpdateGlassCard);
        View changelogContainer = view.findViewById(R.id.changelogContainer);
        TextView tvVersionBadge = view.findViewById(R.id.tvUpdateVersionBadge);
        TextView tvMeta = view.findViewById(R.id.tvUpdateMeta);
        TextView tvChangelog = view.findViewById(R.id.tvUpdateChangelog);

        tvVersionBadge.setText(release.getDisplayVersion());
        GlassSurfaceHelper.applyGlassCard(tvVersionBadge, 999f, true);
        GlassSurfaceHelper.applyGlassCard(changelogContainer, 16f, false);

        StringBuilder meta = new StringBuilder();
        meta.append("v").append(BuildConfig.VERSION_NAME)
                .append(" → ")
                .append(release.getDisplayVersion());
        String sizeStr = AppUpdateManager.formatFileSize(release.apkSizeBytes);
        if (!sizeStr.isEmpty()) {
            meta.append(" · ").append(sizeStr);
        }
        tvMeta.setText(meta.toString());

        String formattedChangelog = AppUpdateManager.formatChangelog(release.changelog);
        if (formattedChangelog.isEmpty()) {
            tvChangelog.setText(R.string.update_changelog_empty);
        } else {
            tvChangelog.setText(formattedChangelog);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(view)
                .create();

        View btnClose = view.findViewById(R.id.btnCloseUpdateDialog);
        View btnLater = view.findViewById(R.id.btnUpdateLater);
        View btnSkip = view.findViewById(R.id.btnUpdateSkip);
        View btnDownload = view.findViewById(R.id.btnUpdateDownload);

        GlassSurfaceHelper.applyGlassButton(btnClose, GlassSurfaceHelper.ButtonVariant.ICON);
        GlassSurfaceHelper.applyGlassButton(btnDownload, GlassSurfaceHelper.ButtonVariant.PRIMARY);
        GlassSurfaceHelper.applyGlassButton(btnLater, GlassSurfaceHelper.ButtonVariant.SECONDARY);
        GlassSurfaceHelper.applyGlassButton(btnSkip, GlassSurfaceHelper.ButtonVariant.GHOST);

        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnLater.setOnClickListener(v -> dialog.dismiss());

        btnSkip.setOnClickListener(v -> {
            new PrefsManager(activity).setSkippedUpdateVersion(release.tagName);
            Toast.makeText(activity, "Версия " + release.getDisplayVersion() + " пропущена", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });

        btnDownload.setOnClickListener(v -> {
            dialog.dismiss();
            AppUpdateManager.downloadAndInstall(activity, release);
        });

        dialog.show();
        GlassSurfaceHelper.applyGlassDialog(dialog, rootCard);
        View scrollChangelog = view.findViewById(R.id.scrollUpdateChangelog);
        if (scrollChangelog != null) {
            int maxHeightPx = Math.round(220f * activity.getResources().getDisplayMetrics().density);
            scrollChangelog.post(() -> {
                if (scrollChangelog.getHeight() > maxHeightPx) {
                    ViewGroup.LayoutParams lp = scrollChangelog.getLayoutParams();
                    lp.height = maxHeightPx;
                    scrollChangelog.setLayoutParams(lp);
                }
            });
        }
        if (dialog.getWindow() != null) {
            DisplayMetrics dm = activity.getResources().getDisplayMetrics();
            dialog.getWindow().setLayout(
                    (int) (dm.widthPixels * 0.92f),
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
        }
        return dialog;
    }
}
