package com.lumina.hotel.ui.customer;

import android.os.Bundle;
import android.util.Log;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.lumina.hotel.R;
import com.lumina.hotel.data.dao.UserDao;
import com.lumina.hotel.model.User;
import com.lumina.hotel.util.AppExecutors;
import com.lumina.hotel.util.MailSender;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Luồng "Quên mật khẩu" gồm 3 bước trong cùng một màn:
 *  1. Nhập email đã đăng ký -> gửi mã OTP 6 số qua Gmail SMTP.
 *  2. Nhập mã OTP -> đối chiếu (hết hạn sau 5 phút).
 *  3. Nhập mật khẩu mới -> đặt lại trong CSDL rồi quay về màn Đăng nhập.
 * Vì mật khẩu lưu dạng băm nên không gửi lại mật khẩu cũ; người dùng tự đặt mật khẩu mới.
 */
public class ForgotPasswordActivity extends AppCompatActivity {

    private static final String TAG = "ForgotPassword";
    private static final long OTP_TTL_MS = 5 * 60 * 1000L; // 5 phút

    private View rootView;
    private ImageButton btnBack;
    private View groupStep1;
    private View groupStep2;
    private View groupStep3;
    private TextInputLayout tilEmail;
    private TextInputEditText edtEmail;
    private TextInputLayout tilOtp;
    private TextInputEditText edtOtp;
    private TextInputLayout tilNewPassword;
    private TextInputEditText edtNewPassword;
    private TextInputLayout tilConfirmPassword;
    private TextInputEditText edtConfirmPassword;
    private TextView tvOtpSentTo;
    private MaterialButton btnSendOtp;
    private MaterialButton btnVerifyOtp;
    private MaterialButton btnResendOtp;
    private MaterialButton btnReset;
    private ProgressBar pbLoading;

    private UserDao userDao;
    private MailSender mailSender;

    private User targetUser;      // tài khoản đang đặt lại mật khẩu
    private String generatedOtp;  // mã OTP hiện hành
    private long otpExpiresAt;    // thời điểm mã hết hiệu lực

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_forgot_password);

        rootView = findViewById(R.id.svForgot);
        btnBack = findViewById(R.id.btnBack);
        groupStep1 = findViewById(R.id.groupStep1);
        groupStep2 = findViewById(R.id.groupStep2);
        groupStep3 = findViewById(R.id.groupStep3);
        tilEmail = findViewById(R.id.tilEmail);
        edtEmail = findViewById(R.id.edtEmail);
        tilOtp = findViewById(R.id.tilOtp);
        edtOtp = findViewById(R.id.edtOtp);
        tilNewPassword = findViewById(R.id.tilNewPassword);
        edtNewPassword = findViewById(R.id.edtNewPassword);
        tilConfirmPassword = findViewById(R.id.tilConfirmPassword);
        edtConfirmPassword = findViewById(R.id.edtConfirmPassword);
        tvOtpSentTo = findViewById(R.id.tvOtpSentTo);
        btnSendOtp = findViewById(R.id.btnSendOtp);
        btnVerifyOtp = findViewById(R.id.btnVerifyOtp);
        btnResendOtp = findViewById(R.id.btnResendOtp);
        btnReset = findViewById(R.id.btnReset);
        pbLoading = findViewById(R.id.pbLoading);

        userDao = new UserDao(getApplicationContext());
        mailSender = new MailSender(getApplicationContext());

        applyWindowInsets();

        btnBack.setOnClickListener(v -> finish());
        btnSendOtp.setOnClickListener(v -> requestOtp());
        btnResendOtp.setOnClickListener(v -> requestOtp());
        btnVerifyOtp.setOnClickListener(v -> verifyOtp());
        btnReset.setOnClickListener(v -> resetPassword());

        showStep(1);
    }

    private void applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    /** Hiện bước đang thao tác, ẩn hai bước còn lại. */
    private void showStep(int step) {
        groupStep1.setVisibility(step == 1 ? View.VISIBLE : View.GONE);
        groupStep2.setVisibility(step == 2 ? View.VISIBLE : View.GONE);
        groupStep3.setVisibility(step == 3 ? View.VISIBLE : View.GONE);
    }

    // ---------------- BƯỚC 1 + 2: GỬI MÃ OTP ----------------

    private void requestOtp() {
        String email = text(edtEmail);
        tilEmail.setError(null);

        if (email.isEmpty()) {
            tilEmail.setError(getString(R.string.error_field_required));
            return;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.setError(getString(R.string.error_email_invalid));
            return;
        }

        hideKeyboard();
        setLoading(true);

        AppExecutors.io(() -> {
            User user = userDao.findByEmail(email);
            if (user == null) {
                AppExecutors.runOnUiSafe(this, () -> {
                    setLoading(false);
                    tilEmail.setError(getString(R.string.forgot_error_email_not_found));
                });
                return;
            }

            String otp = generateOtp();
            boolean sent = true;
            try {
                mailSender.send(email, getString(R.string.mail_subject_reset_otp), buildOtpBody(otp));
            } catch (Exception e) {
                sent = false;
                Log.e(TAG, "Gửi email OTP thất bại", e);
            }

            final boolean ok = sent;
            AppExecutors.runOnUiSafe(this, () -> {
                setLoading(false);
                if (!ok) {
                    Snackbar.make(rootView, R.string.forgot_error_send_mail,
                            Snackbar.LENGTH_LONG).show();
                    return;
                }
                targetUser = user;
                generatedOtp = otp;
                otpExpiresAt = System.currentTimeMillis() + OTP_TTL_MS;
                tvOtpSentTo.setText(getString(R.string.forgot_otp_sent_to, email));
                edtOtp.setText("");
                showStep(2);
            });
        });
    }

    private void verifyOtp() {
        String otp = text(edtOtp);
        tilOtp.setError(null);

        if (otp.isEmpty()) {
            tilOtp.setError(getString(R.string.forgot_error_otp_required));
            return;
        }
        boolean valid = generatedOtp != null
                && otp.equals(generatedOtp)
                && System.currentTimeMillis() <= otpExpiresAt;
        if (!valid) {
            tilOtp.setError(getString(R.string.forgot_error_otp_invalid));
            return;
        }
        hideKeyboard();
        showStep(3);
    }

    // ---------------- BƯỚC 3: ĐẶT LẠI MẬT KHẨU ----------------

    private void resetPassword() {
        String newPassword = text(edtNewPassword);
        String confirm = text(edtConfirmPassword);
        tilNewPassword.setError(null);
        tilConfirmPassword.setError(null);

        if (newPassword.isEmpty()) {
            tilNewPassword.setError(getString(R.string.error_field_required));
            return;
        }
        if (newPassword.length() < 6) {
            tilNewPassword.setError(getString(R.string.error_password_too_short));
            return;
        }
        if (!newPassword.equals(confirm)) {
            tilConfirmPassword.setError(getString(R.string.error_password_not_match));
            return;
        }

        final int userId = targetUser.getId();
        hideKeyboard();
        setLoading(true);

        AppExecutors.io(() -> {
            int rows = userDao.resetPassword(userId, newPassword);
            AppExecutors.runOnUiSafe(this, () -> {
                setLoading(false);
                if (rows > 0) {
                    Snackbar.make(rootView, R.string.forgot_reset_success,
                            Snackbar.LENGTH_LONG).show();
                    // Quay lại màn Đăng nhập; đóng luôn màn này.
                    finish();
                } else {
                    Snackbar.make(rootView, R.string.error_network,
                            Snackbar.LENGTH_LONG).show();
                }
            });
        });
    }

    // ---------------- TIỆN ÍCH ----------------

    /** Sinh mã OTP gồm 6 chữ số (có thể bắt đầu bằng 0). */
    private String generateOtp() {
        int value = new SecureRandom().nextInt(1_000_000);
        return String.format(Locale.US, "%06d", value);
    }

    private String buildOtpBody(String otp) {
        return "Xin chào,\n\n"
                + "Mã xác nhận đặt lại mật khẩu Lumina Hotel của bạn là: " + otp + "\n"
                + "Mã có hiệu lực trong 5 phút. Nếu bạn không yêu cầu, hãy bỏ qua email này.\n\n"
                + "Trân trọng,\nLumina Hotel";
    }

    private void setLoading(boolean loading) {
        pbLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
        boolean enabled = !loading;
        btnSendOtp.setEnabled(enabled);
        btnVerifyOtp.setEnabled(enabled);
        btnResendOtp.setEnabled(enabled);
        btnReset.setEnabled(enabled);
    }

    private void hideKeyboard() {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) {
            imm.hideSoftInputFromWindow(rootView.getWindowToken(), 0);
        }
    }

    private String text(TextInputEditText edt) {
        return edt.getText() == null ? "" : edt.getText().toString().trim();
    }
}
