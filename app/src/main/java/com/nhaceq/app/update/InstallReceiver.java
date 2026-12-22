package com.nhaceq.app.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

import com.nhaceq.app.R;

/** Nhận kết quả từ trình cài đặt của Android và mở màn hình xin xác nhận. */
public final class InstallReceiver extends BroadcastReceiver {
    @Override
    @SuppressWarnings("deprecation") // cách đọc mới cần Android 13
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        } else if (status != PackageInstaller.STATUS_SUCCESS
                && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            android.util.Log.e("InstallReceiver", "Cài thất bại: "
                    + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            Toast.makeText(context, R.string.update_failed, Toast.LENGTH_LONG).show();
        }
    }
}