package fr.ttrainer.common;

import org.springframework.http.HttpStatus;

/** Erreur attendue, dont le message est destiné à l'utilisateur. */
public class ApiException extends RuntimeException {
    public final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public static ApiException invalid(String message) { return new ApiException(HttpStatus.BAD_REQUEST, message); }

    public static ApiException notFound(String message) { return new ApiException(HttpStatus.NOT_FOUND, message); }
}
