/**
 * ApkSignature —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** APK 签名：v1 证书解析（META-INF/*.RSA|DSA|EC）+ v2/v3 签名块存在性检测 */
public final class ApkSignature {

    public static final class CertInfo {
        public final String subject;
        public final String issuer;
        public final String serial;
        public final String notBefore;
        public final String notAfter;
        public final String sha1;
        public final String sha256;

        CertInfo(String subject, String issuer, String serial, String notBefore, String notAfter,
                 String sha1, String sha256) {
            this.subject = subject;
            this.issuer = issuer;
            this.serial = serial;
            this.notBefore = notBefore;
            this.notAfter = notAfter;
            this.sha1 = sha1;
            this.sha256 = sha256;
        }
    }

    public static final class Result {
        public final List<CertInfo> certs = new ArrayList<CertInfo>();
        public boolean v1;
        public boolean v2;
        public boolean v3;

        public String schemes() {
            StringBuilder b = new StringBuilder();
            if (v1) b.append("v1 ");
            if (v2) b.append("v2 ");
            if (v3) b.append("v3 ");
            return b.length() == 0 ? "无" : b.toString().trim();
        }
    }

    private ApkSignature() {
    }

    public static Result read(File apk) {
        Result r = new Result();
        try {
            readV1(apk, r);
        } catch (Exception ignored) {
        }
        try {
            readSchemes(apk, r);
        } catch (Exception ignored) {
        }
        return r;
    }

    private static void readV1(File apk, Result r) throws IOException {
        ZipFile zip = new ZipFile(apk);
        Set<String> seen = new LinkedHashSet<String>();
        try {
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                String lower = n.toLowerCase();
                if (!lower.startsWith("meta-inf/")) continue;
                if (!(lower.endsWith(".rsa") || lower.endsWith(".dsa") || lower.endsWith(".ec"))) continue;
                if (e.getSize() > 10 * 1024 * 1024) continue;
                InputStream in = zip.getInputStream(e);
                try {
                    byte[] data = ApkInfo.readAll(in, 10 * 1024 * 1024);
                    try {
                        CertificateFactory cf = CertificateFactory.getInstance("X.509");
                        Collection<? extends Certificate> cs =
                                cf.generateCertificates(new ByteArrayInputStream(data));
                        for (Certificate c : cs) {
                            if (!(c instanceof X509Certificate)) continue;
                            X509Certificate x = (X509Certificate) c;
                            String sha256 = fingerprint(x, "SHA-256");
                            if (!seen.add(sha256)) continue;
                            r.certs.add(new CertInfo(
                                    x.getSubjectX500Principal().getName(),
                                    x.getIssuerX500Principal().getName(),
                                    x.getSerialNumber().toString(16),
                                    fmt(x.getNotBefore()), fmt(x.getNotAfter()),
                                    fingerprint(x, "SHA-1"), sha256));
                            r.v1 = true;
                        }
                    } catch (Exception ignored) {
                        // 单个签名文件解析失败不影响其他证书
                    }
                } finally {
                    in.close();
                }
            }
        } finally {
            zip.close();
        }
    }

    private static void readSchemes(File apk, Result r) throws IOException {
        RandomAccessFile raf = new RandomAccessFile(apk, "r");
        try {
            long len = raf.length();
            int tail = (int) Math.min(len, 66000);
            if (tail < 22) return;
            byte[] b = new byte[tail];
            raf.seek(len - tail);
            raf.readFully(b);
            int eocd = -1;
            for (int i = tail - 22; i >= 0; i--) {
                if (u32(b, i) == 0x06054b50) {
                    eocd = i;
                    break;
                }
            }
            if (eocd < 0) return;
            long cdOffset = u32(b, eocd + 16) & 0xFFFFFFFFL;
            if (cdOffset < 32 || cdOffset > len) return;
            byte[] magic = new byte[16];
            raf.seek(cdOffset - 16);
            raf.readFully(magic);
            if (!"APK Sig Block 42".equals(new String(magic, StandardCharsets.ISO_8859_1))) return;
            byte[] sz = new byte[8];
            raf.seek(cdOffset - 24);
            raf.readFully(sz);
            long blockSize = le64(sz);
            long blockStart = cdOffset - blockSize - 8;
            if (blockStart < 0 || blockStart >= cdOffset) return;
            long dataEnd = cdOffset - 24;
            long pos = blockStart + 8;
            byte[] pair = new byte[12];
            int guard = 0;
            while (pos + 12 <= dataEnd && guard++ < 10000) {
                raf.seek(pos);
                raf.readFully(pair);
                long pairSize = le64(pair);
                int id = (pair[8] & 0xFF) | ((pair[9] & 0xFF) << 8)
                        | ((pair[10] & 0xFF) << 16) | ((pair[11] & 0xFF) << 24);
                if (pairSize < 4 || pairSize > dataEnd - pos) break;
                if (id == 0x7109871a) r.v2 = true;
                else if (id == 0x1b93ad61) r.v3 = true;
                pos += 8 + pairSize;
            }
        } finally {
            raf.close();
        }
    }

    private static String fingerprint(X509Certificate c, String alg) {
        try {
            MessageDigest md = MessageDigest.getInstance(alg);
            byte[] d = md.digest(c.getEncoded());
            StringBuilder b = new StringBuilder();
            for (byte x : d) {
                if (b.length() > 0) b.append(':');
                b.append(String.format("%02X", x & 0xFF));
            }
            return b.toString();
        } catch (Exception e) {
            return "?";
        }
    }

    private static String fmt(Date d) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(d);
        } catch (Exception e) {
            return String.valueOf(d);
        }
    }

    private static int u32(byte[] d, int p) {
        return (d[p] & 0xFF) | ((d[p + 1] & 0xFF) << 8)
                | ((d[p + 2] & 0xFF) << 16) | ((d[p + 3] & 0xFF) << 24);
    }

    private static long le64(byte[] d) {
        long v = 0;
        for (int i = 7; i >= 0; i--) v = (v << 8) | (d[i] & 0xFFL);
        return v;
    }
}
