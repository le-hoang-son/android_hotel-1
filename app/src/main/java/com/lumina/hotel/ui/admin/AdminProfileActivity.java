package com.lumina.hotel.ui.admin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.lumina.hotel.R;
import com.lumina.hotel.data.dao.UserDao;
import com.lumina.hotel.ui.customer.LoginActivity;
import com.lumina.hotel.util.AppExecutors;
import com.lumina.hotel.util.SessionManager;

/**
 * Hồ sơ quản trị — mở từ avatar ở Dashboard (SPEC 14).
 * Hiển thị thông tin phiên hiện tại (tên/email) + đổi mật khẩu + nút đăng xuất.
 */
public class AdminProfileActivity extends AppCompatActivity {

    private TextView tvProfileName;
    private TextView tvProfileEmail;
    private TextView tvProfileAvatarInitial;
    private ImageButton btnBack;
    private MaterialButton btnLogout;
    private MaterialButton btnChangePassword;   // FIX #9
    private SessionManager sessionManager;
    private UserDao userDao;                    // FIX #9

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_admin_profile);

        tvProfileName = findViewById(R.id.tvProfileName);
        tvProfileEmail = findViewById(R.id.tvProfileEmail);
        tvProfileAvatarInitial = findViewById(R.id.tvProfileAvatarInitial);
        btnBack = findViewById(R.id.btnBack);
        btnLogout = findViewById(R.id.btnLogout);
        btnChangePassword = findViewById(R.id.btnChangePassword);   // FIX #9

        View rootView = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        sessionManager = new SessionManager(this);
        userDao = new UserDao(this);   // FIX #9

        String fullName = sessionManager.getFullName();
        tvProfileName.setText(fullName);
        tvProfileEmail.setText(sessionManager.getEmail());
        tvProfileAvatarInitial.setText(initialOf(fullName));

        btnBack.setOnClickListener(v -> finish());
        btnLogout.setOnClickListener(v -> confirmLogout());
        if (btnChangePassword != null) {
            btnChangePassword.setOnClickListener(v -> showChangePasswordDialog());
        }
    }

    /** FIX #9: Dialog đổi mật khẩu admin (dùng chung layout dialog_change_password). */
    private void showChangePasswordDialog() {
        View form = getLayoutInflater().inflate(R.layout.dialog_change_password, null);
        TextInputLayout tilCurrent = form.findViewById(R.id.tilCurrentPassword);
        TextInputLayout tilNew = form.findViewById(R.id.tilNewPassword);
        TextInputLayout tilConfirm = form.findViewById(R.id.tilConfirmPassword);
        TextInputEditText edtCurrent = form.findViewById(R.id.edtCurrentPassword);
        TextInputEditText edtNew = form.findViewById(R.id.edtNewPassword);
        TextInputEditText edtConfirm = form.findViewById(R.id.edtConfirmPassword);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.profile_menu_change_password)
                .setView(form)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, null);
        AlertDialog dialog = builder.create();
        // Ghi đè listener SAU create/show: mặc định nút dương sẽ tự đóng dialog kể cả khi
        // dữ liệu sai, khiến setError() không kịp hiển thị. Ghi đè để giữ dialog mở khi lỗi.
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String oldPass = text(edtCurrent);
                    String newPass = text(edtNew);
                    String confirm = text(edtConfirm);
                    tilCurrent.setError(null);
                    tilNew.setError(null);
                    tilConfirm.setError(null);

                    if (oldPass.isEmpty()) {
                        tilCurrent.setError(getString(R.string.error_field_required));
                        return;
                    }
                    if (newPass.length() < 6) {
                        tilNew.setError(getString(R.string.error_password_too_short));
                        return;
                    }
                    if (!newPass.equals(confirm)) {
                        tilConfirm.setError(getString(R.string.error_password_not_match));
                        return;
                    }

                    int userId = sessionManager.getUserId();
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    AppExecutors.io(() -> {
                        boolean ok = userDao.updatePassword(userId, oldPass, newPass) > 0;
                        AppExecutors.runOnUiSafe(this, () -> {
                            if (ok) {
                                dialog.dismiss();
                                Snackbar.make(findViewById(android.R.id.content),
                                        R.string.profile_password_changed, Snackbar.LENGTH_SHORT).show();
                            } else {
                                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                                tilCurrent.setError(getString(R.string.profile_password_wrong_old));
                            }
                        });
                    });
                }));
        dialog.show();
    }

    private String text(TextInputEditText edt) {
        return edt.getText() == null ? "" : edt.getText().toString().trim();
    }

    private void confirmLogout() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.profile_menu_logout)
                .setMessage(R.string.profile_confirm_logout)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_logout, (d, w) -> doLogout())
                .show();
    }

    /** Xóa sạch phiên + xóa sạch back stack, để bấm Back từ màn Đăng nhập không quay lại được Admin. */
    private void doLogout() {
        sessionManager.clear();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    /**
     * Chữ cái đầu tên, hiển thị trong avatar — SessionManager chỉ lưu chuỗi tên
     * (không có sẵn hàm getInitial() như model User bên khách).
     */
    private String initialOf(String fullName) {
        if (fullName == null || fullName.trim().isEmpty()) return "A";
        return fullName.trim().substring(0, 1).toUpperCase();
    }
}
