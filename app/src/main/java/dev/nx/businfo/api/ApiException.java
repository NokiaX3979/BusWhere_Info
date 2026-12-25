package dev.nx.businfo.api;

/** 带中文提示的接口异常，message 直接可以展示给用户。 */
public class ApiException extends Exception {

    public ApiException(String message) {
        super(message);
    }

    public ApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
