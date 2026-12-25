package dev.nx.businfo.api;

import android.util.Base64;

import org.json.JSONObject;

import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * 车来了 H5 接口用到的签名与解密。
 * 盐值和 AES 密钥来自公开网页脚本（scripts-*.js），协议一变只改这里。
 */
public final class Crypto {

    private static final String SALT = "qwihrnbtmj";
    private static final String AES_KEY = "422556651C7F7B2B5C266EED06068230";

    private Crypto() {
    }

    public static String md5Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * cryptoSign = md5(JSON 去掉花括号、':'→'='、','→'&' 后拼上盐)。
     * 参与签名的字段顺序就是 put 的顺序（Android 的 org.json 用 LinkedHashMap 保序）。
     */
    public static JSONObject sign(JSONObject params) {
        try {
            String json = params.toString();
            String body = json.substring(1, json.length() - 1).replace(":", "=").replace(",", "&");
            params.put("cryptoSign", md5Hex(body + SALT));
            return params;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** encryptResult 是 Base64 的 AES-256-ECB/PKCS5Padding 密文。 */
    public static String decrypt(String base64) {
        try {
            byte[] data = Base64.decode(base64, Base64.DEFAULT);
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(AES_KEY.getBytes("UTF-8"), "AES"));
            return new String(cipher.doFinal(data), "UTF-8");
        } catch (Exception e) {
            throw new RuntimeException("解密失败", e);
        }
    }
}
