package com.portfolio.taskqueue.exception;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.portfolio.taskqueue.dto.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.ErrorResponseException;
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
                                        ex.getName(), invalidValueMessage(ex.getRequiredType()))));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.fail(body));
    }

    /** A tarefa foi alterada por outra operação (ex.: o worker a reservou) entre a leitura e a escrita. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse<Void>> handleOptimisticLock(OptimisticLockingFailureException ex) {
        ApiErrorResponse body =
                new ApiErrorResponse(
                        "CONFLICT",
                        "A tarefa foi alterada por outra operação. Consulte o estado atual e tente novamente.",
                        null);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.fail(body));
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
        List<ApiErrorResponse.FieldErrorDetail> details = null;
        if (ex.getCause() instanceof InvalidFormatException ife && !ife.getPath().isEmpty()) {
            String field =
                    ife.getPath().stream()
                            .map(ref -> ref.getFieldName() != null ? ref.getFieldName() : "[" + ref.getIndex() + "]")
                            .collect(Collectors.joining("."));
            details = List.of(new ApiErrorResponse.FieldErrorDetail(field, invalidValueMessage(ife.getTargetType())));
        }
        ApiErrorResponse body =
                new ApiErrorResponse(
                        "BAD_REQUEST",
                        "Corpo da requisição inválido ou malformado.",
                        details);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.fail(body));
    }

    /**
     * Exceções do próprio Spring MVC que já carregam o status HTTP correto (rota inexistente → 404,
     * método não suportado → 405, Content-Type não suportado → 415 etc.).
     */
    @ExceptionHandler(ErrorResponseException.class)
    public ResponseEntity<ApiResponse<Void>> handleSpringErrorResponse(ErrorResponseException ex) {
        return fromErrorResponse(ex);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGeneric(Exception ex) {
        if (ex instanceof ErrorResponse errorResponse) {
            return fromErrorResponse(errorResponse);
        }
        log.error("Erro não tratado", ex);
        ApiErrorResponse body =
                new ApiErrorResponse(
                        "INTERNAL_ERROR",
                        "Ocorreu um erro inesperado. Tente novamente mais tarde.",
                        null);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.fail(body));
    }

    private ResponseEntity<ApiResponse<Void>> fromErrorResponse(ErrorResponse errorResponse) {
        HttpStatusCode status = errorResponse.getStatusCode();
        String code;
        String message;
        if (status.value() == HttpStatus.NOT_FOUND.value()) {
            code = "NOT_FOUND";
            message = "Recurso não encontrado.";
        } else if (status.value() == HttpStatus.METHOD_NOT_ALLOWED.value()) {
            code = "METHOD_NOT_ALLOWED";
            message = "Método HTTP não suportado para este recurso.";
        } else if (status.value() == HttpStatus.UNSUPPORTED_MEDIA_TYPE.value()) {
            code = "UNSUPPORTED_MEDIA_TYPE";
            message = "Content-Type não suportado. Use application/json.";
        } else if (status.is4xxClientError()) {
            code = "BAD_REQUEST";
            message = "Requisição inválida.";
        } else {
            log.error("Erro do framework com status {}", status, (Throwable) errorResponse);
            code = "INTERNAL_ERROR";
            message = "Ocorreu um erro inesperado. Tente novamente mais tarde.";
        }
        return ResponseEntity.status(status).body(ApiResponse.fail(new ApiErrorResponse(code, message, null)));
    }

    private static String invalidValueMessage(Class<?> targetType) {
        if (targetType != null && targetType.isEnum()) {
            String accepted =
                    Arrays.stream(targetType.getEnumConstants())
                            .map(Object::toString)
                            .collect(Collectors.joining(", "));
            return "Valor inválido. Valores aceitos: " + accepted + ".";
        }
        return "Valor informado não é válido.";
    }

    private ApiErrorResponse.FieldErrorDetail mapFieldError(FieldError fe) {
        String field = fe.getField();
        String msg = fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "Valor inválido.";
        return new ApiErrorResponse.FieldErrorDetail(field, msg);
    }
}
