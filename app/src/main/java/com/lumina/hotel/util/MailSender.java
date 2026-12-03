package com.lumina.hotel.util;

import android.content.Context;

import com.lumina.hotel.R;

import java.util.Properties;

import javax.mail.Authenticator;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.PasswordAuthentication;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;

/**
 * Gửi email qua Gmail SMTP (JavaMail bản dành cho Android), dùng cho luồng "Quên mật khẩu".
 *
 * Tài khoản gửi và App Password lấy từ strings.xml (mail_sender_email / mail_sender_app_password).
 * LƯU Ý: thao tác này là I/O mạng đồng bộ nên PHẢI gọi trên luồng nền (AppExecutors.io),
 * nếu gọi trên luồng giao diện sẽ gây NetworkOnMainThreadException.
 */
public class MailSender {

    private static final String HOST = "smtp.gmail.com";
    private static final String PORT = "587";

    private final String senderEmail;
    private final String senderPassword;

    public MailSender(Context context) {
        this.senderEmail = context.getString(R.string.mail_sender_email);
        // Gmail hiển thị App Password thành 4 nhóm cách nhau bởi dấu cách; SMTP cần chuỗi liền nhau.
        this.senderPassword = context.getString(R.string.mail_sender_app_password).replace(" ", "");
    }

    /** Gửi một email văn bản thuần tới {@code to}. Ném MessagingException nếu gửi thất bại. */
    public void send(String to, String subject, String body) throws MessagingException {
        Properties props = new Properties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.host", HOST);
        props.put("mail.smtp.port", PORT);
        props.put("mail.smtp.ssl.trust", HOST);

        Session session = Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(senderEmail, senderPassword);
            }
        });

        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(senderEmail));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
        message.setSubject(subject, "UTF-8");
        message.setText(body, "UTF-8");
        Transport.send(message);
    }
}
