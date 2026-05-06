package com.portfolio.taskqueue.exception;

import com.portfolio.taskqueue.dto.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(TaskNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(TaskNotFoundException ex) {
        ApiErrorResponse body =
                new ApiErrorResponse("NOT_FOUND", ex.getMessage(), null);
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.fail(body));
    }

    @ExceptionHandler(TaskConflictException.class)
    public ResponseEntity<ApiResponse<Void>> handleConflict(TaskConflictException ex) {
        ApiErrorResponse body =
                new ApiErrorResponse("CONFLICT", ex.getMessage(), null);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.fail(body));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
        List<ApiErrorResponse.FieldErrorDetail> details =
                ex.getBindingResult().getFieldErrors().stream()
                        .map(this::mapFieldError)
                        .collect(Collectors.toList());
        ApiErrorResponse body =
                new ApiErrorResponse(
                        "VALIDATION_ERROR",
                        "Existem campos inválidos na requisição.",
                        details);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.fail(body));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraint(ConstraintViolationException ex) {
        List<ApiErrorResponse.FieldErrorDetail> details =
                ex.getConstraintViolations().stream()
                        .map(
                                v ->
                                        new ApiErrorResponse.FieldErrorDetail(
                                                v.getPropertyPath().toString(), v.getMessage()))
                        .collect(Collectors.toList());
        ApiErrorResponse body =
                new ApiErrorResponse(
                        "VALIDATION_ERROR",
                        "Existem campos inválidos na requisição.",
                        details);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.fail(body));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        ApiErrorResponse body =
                new ApiErrorResponse(
                        "BAD_REQUEST",
                        "Parâmetro inválido na requisição.",
                        List.of(
                                new ApiErrorResponse.FieldErrorDetail(
                                        ex.getName(), "Valor informado não é válido.")));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.fail(body));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        ApiErrorResponse body =
                new ApiErrorResponse(
                        "BAD_REQUEST",
                        ex.getMessage() != null ? ex.getMessage() : "Requisição inválida.",
                        null);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.fail(body));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnreadable(HttpMessageNotReadableException ex) {
        ApiErrorResponse body =
                new ApiErrorResponse(
                        "BAD_REQUEST",
                        "Corpo da requisição inválido ou malformado.",
                        null);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.fail(body));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGeneric(Exception ex) {
        log.error("Erro não tratado", ex);
        ApiErrorResponse body =
                new ApiErrorResponse(
                        "INTERNAL_ERROR",
                        "Ocorreu um erro inesperado. Tente novamente mais tarde.",
                        null);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.fail(body));
    }

    private ApiErrorResponse.FieldErrorDetail mapFieldError(FieldError fe) {
        String field = fe.getField();
        String msg = fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "Valor inválido.";
        return new ApiErrorResponse.FieldErrorDetail(field, msg);
    }
}
