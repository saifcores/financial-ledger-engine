package com.manarix.ledger.shared.api;

import com.manarix.ledger.shared.application.BusinessRejection;
import com.manarix.ledger.shared.application.ErrorCodes;
import com.manarix.ledger.shared.domain.CurrencyMismatchException;
import com.manarix.ledger.shared.domain.UnbalancedJournalException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(BusinessRejection.class)
    public ProblemDetail business(BusinessRejection rejection) {
        return problem(
                rejection.status(),
                rejection.code(),
                rejection.title(),
                rejection.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail invalid(MethodArgumentNotValidException exception) {
        return problem(
                HttpStatus.BAD_REQUEST.value(),
                ErrorCodes.VALIDATION_ERROR,
                "Validation failed",
                "The request payload is invalid.");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail unreadable(HttpMessageNotReadableException exception) {
        return problem(
                HttpStatus.BAD_REQUEST.value(),
                ErrorCodes.VALIDATION_ERROR,
                "Validation failed",
                "The request payload is invalid.");
    }

    @ExceptionHandler(CurrencyMismatchException.class)
    public ProblemDetail currency(CurrencyMismatchException exception) {
        return problem(
                HttpStatus.UNPROCESSABLE_CONTENT.value(),
                ErrorCodes.CURRENCY_MISMATCH,
                "Currency mismatch",
                exception.getMessage());
    }

    @ExceptionHandler(UnbalancedJournalException.class)
    public ProblemDetail journal(UnbalancedJournalException exception) {
        log.error("Unbalanced journal was refused", exception);
        return problem(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                ErrorCodes.INTERNAL_ERROR,
                "Internal error",
                "The journal could not be posted.");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception exception) {
        log.error("Unhandled error correlationId={}", Correlation.current(), exception);
        return problem(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                ErrorCodes.INTERNAL_ERROR,
                "Internal error",
                "The request could not be completed.");
    }

    private static ProblemDetail problem(
            int status,
            String code,
            String title,
            String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(
                HttpStatusCode.valueOf(status), detail);
        body.setTitle(title);
        body.setProperty("code", code);
        body.setProperty("correlationId", Correlation.current());
        return body;
    }
}
