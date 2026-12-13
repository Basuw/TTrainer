package fr.ttrainer.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ErrorHandler {
    @ExceptionHandler
    ProblemDetail api(ApiException e) { return ProblemDetail.forStatusAndDetail(e.status, e.getMessage()); }

    @ExceptionHandler
    ProblemDetail validation(MethodArgumentNotValidException e) {
        var error = e.getBindingResult().getFieldErrors().stream().findFirst();
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                error.map(f -> f.getDefaultMessage()).orElse("Certaines informations sont invalides."));
    }

    @ExceptionHandler
    ProblemDetail unreadable(HttpMessageNotReadableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Certaines informations sont invalides.");
    }
}
