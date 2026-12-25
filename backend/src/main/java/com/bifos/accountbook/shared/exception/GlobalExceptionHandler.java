package com.bifos.accountbook.shared.exception;

import com.bifos.accountbook.shared.dto.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.exc.InputCoercionException;
import tools.jackson.core.exc.StreamReadException;

/**
 * 전역 예외 처리 핸들러
 *
 * <p>Spring MVC의 모든 예외를 통합 처리하는 설정 클래스입니다. {@code @RestControllerAdvice}를 통해 모든 컨트롤러의 예외를 가로채어 표준화된
 * 응답을 제공합니다.
 *
 * <p>처리 예외 유형: - BusinessException: 비즈니스 로직 예외 - Validation 예외: {@code @Valid} 검증 실패 - 인증/인가 예외:
 * Spring Security - IllegalArgumentException, IllegalStateException - 기타 모든 예외
 */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

  private final Environment environment;

  /** BusinessException 처리 커스텀 비즈니스 예외 처리 */
  @ExceptionHandler(BusinessException.class)
  public ResponseEntity<ApiErrorResponse> handleBusinessException(
      BusinessException e, HttpServletRequest request) {

    if (e.getErrorCode().getHttpStatus().is5xxServerError()) {
      log.error(
          "BusinessException occurred: code={}, message={}",
          e.getErrorCode().getCode(),
          e.getMessage(),
          e);
    } else {
      log.warn(
          "BusinessException occurred: code={}, message={}",
          e.getErrorCode().getCode(),
          e.getMessage());
    }

    ApiErrorResponse errorResponse =
        ApiErrorResponse.builder()
            .success(false)
            .status(e.getErrorCode().getStatusCode())
            .code(e.getErrorCode().getCode())
            .message(e.getMessage())
            .path(request.getRequestURI())
            .timestamp(java.time.LocalDateTime.now())
            .data(e.getData())
            .parameters(isDebugMode() && !e.getParameters().isEmpty() ? e.getParameters() : null)
            .debugInfo(isDebugMode() && !e.getDebugInfo().isEmpty() ? e.getDebugInfo() : null)
            .build();

    return ResponseEntity.status(e.getErrorCode().getHttpStatus()).body(errorResponse);
  }

  /**
   * 타입 불일치 예외 처리 Request Parameter 타입이 맞지 않을 때 발생
   *
   * <p>예외 메시지에도 보낸 값이 들어 있어 예외를 로그에 넘기지 않는다 (backend/docs/flow.md 의 「로그」).
   */
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ApiErrorResponse> handleMethodArgumentTypeMismatchException(
      MethodArgumentTypeMismatchException ex, WebRequest request) {
    log.warn("Type mismatch: parameter={}, requiredType={}", ex.getName(), ex.getRequiredType());

    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(
            ApiErrorResponse.of(
                String.format("'%s' 파라미터의 타입이 올바르지 않습니다", ex.getName()),
                ApiErrorResponse.ErrorDetails.builder()
                    .code("INVALID_TYPE")
                    .field(ex.getName())
                    .rejectedValue(ex.getValue())
                    .build()));
  }

  /** 필수 Request Parameter 누락은 400 으로 응답한다. 처리하지 않으면 일반 예외로 잡혀 500 이 된다. */
  @ExceptionHandler(MissingServletRequestParameterException.class)
  public ResponseEntity<ApiErrorResponse> handleMissingServletRequestParameterException(
      MissingServletRequestParameterException ex) {
    log.warn("Missing request parameter: {}", ex.getParameterName());

    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(
            ApiErrorResponse.of(
                String.format("'%s' 파라미터는 필수입니다", ex.getParameterName()),
                ApiErrorResponse.ErrorDetails.builder()
                    .code("MISSING_PARAMETER")
                    .field(ex.getParameterName())
                    .build()));
  }

  /**
   * 요청 본문이 없거나 읽을 수 없으면 400 으로 응답한다. 처리하지 않으면 일반 예외로 잡혀 500 이 된다.
   *
   * <p>예외 메시지에는 보낸 값이 들어 있어 로그와 응답에 싣지 않는다 (backend/docs/flow.md 의 「로그」).
   */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ApiErrorResponse> handleHttpMessageNotReadableException(
      HttpMessageNotReadableException ex) {
    String field = findUnreadableField(ex);
    log.warn("Unreadable request body: field={}", field);

    String message =
        field != null
            ? String.format("'%s' 필드의 형식이 올바르지 않습니다", field)
            : "요청 본문이 없거나 JSON 형식이 올바르지 않습니다";
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(
            ApiErrorResponse.of(
                message,
                ApiErrorResponse.ErrorDetails.builder()
                    .code("INVALID_REQUEST_BODY")
                    .field(field)
                    .build()));
  }

  /** 값의 형식이 맞지 않는 필드의 경로. 예: items[1].amount. JSON 자체가 깨졌거나 본문이 없으면 null 이다. */
  private static String findUnreadableField(HttpMessageNotReadableException ex) {
    // 숫자가 int 범위를 넘으면 InputCoercionException 이고, 나머지 StreamReadException 은 JSON 문법 오류다
    if (!(ex.getCause() instanceof JacksonException cause)
        || (cause instanceof StreamReadException && !(cause instanceof InputCoercionException))) {
      return null;
    }
    StringBuilder path = new StringBuilder();
    for (JacksonException.Reference reference : cause.getPath()) {
      if (reference.getPropertyName() == null) {
        path.append('[').append(reference.getIndex()).append(']');
      } else {
        path.append(path.isEmpty() ? "" : ".").append(reference.getPropertyName());
      }
    }
    return path.isEmpty() ? null : path.toString();
  }

  /**
   * Validation 예외 처리
   *
   * <p>로그에는 필드와 어긴 규칙의 이름(NotBlank 등)만 남긴다. 예외 메시지에는 보낸 값이 들어 있고, 검증 문구에도 값을 끼워 넣을 수 있다.
   */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiErrorResponse> handleValidationExceptions(
      MethodArgumentNotValidException ex) {
    List<ApiErrorResponse.ErrorDetails> errorDetails =
        ex.getBindingResult().getAllErrors().stream()
            .map(
                error -> {
                  String fieldName = ((FieldError) error).getField();
                  String errorMessage = error.getDefaultMessage();
                  Object rejectedValue = ((FieldError) error).getRejectedValue();

                  return ApiErrorResponse.ErrorDetails.builder()
                      .code("VALIDATION_ERROR")
                      .field(fieldName)
                      .rejectedValue(rejectedValue)
                      .message(errorMessage)
                      .build();
                })
            .collect(Collectors.toList());

    log.warn(
        "Validation error: {}",
        ex.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getField() + "=" + error.getCode())
            .collect(Collectors.joining(", ")));

    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ApiErrorResponse.of("입력값 검증에 실패했습니다.", errorDetails));
  }

  /** 인증 예외 처리 */
  @ExceptionHandler({AuthenticationException.class, BadCredentialsException.class})
  public ResponseEntity<ApiErrorResponse> handleAuthenticationException(
      AuthenticationException ex, WebRequest request) {
    log.error("Authentication error: {}", ex.getMessage(), ex);

    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .body(
            ApiErrorResponse.of(
                "인증에 실패했습니다.",
                ApiErrorResponse.ErrorDetails.builder().code("AUTHENTICATION_FAILED").build()));
  }

  /** 권한 예외 처리 */
  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<ApiErrorResponse> handleAccessDeniedException(
      AccessDeniedException ex, WebRequest request) {
    log.error("Access denied: {}", ex.getMessage(), ex);

    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(
            ApiErrorResponse.of(
                "접근 권한이 없습니다.",
                ApiErrorResponse.ErrorDetails.builder().code("ACCESS_DENIED").build()));
  }

  /**
   * IllegalArgumentException 처리
   *
   * <p>메시지에 보낸 값이 들어 있을 수 있어 로그에서 뺀다. 서버 오류로도 생기는 예외라 스택은 남긴다.
   */
  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<ApiErrorResponse> handleIllegalArgumentException(
      IllegalArgumentException ex, WebRequest request) {
    log.error("Illegal argument", new MessageOmittedException(ex));

    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(
            ApiErrorResponse.of(
                ex.getMessage(),
                ApiErrorResponse.ErrorDetails.builder().code("INVALID_ARGUMENT").build()));
  }

  /** IllegalStateException 처리 */
  @ExceptionHandler(IllegalStateException.class)
  public ResponseEntity<ApiErrorResponse> handleIllegalStateException(
      IllegalStateException ex, WebRequest request) {
    log.error("Illegal state: {}", ex.getMessage(), ex);

    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(
            ApiErrorResponse.of(
                ex.getMessage(),
                ApiErrorResponse.ErrorDetails.builder().code("INVALID_STATE").build()));
  }

  /**
   * NoResourceFoundException 처리 요청한 리소스를 찾을 수 없을 때 발생
   *
   * <p>경로에 초대 토큰이 들어 있을 수 있어 로그에 싣지 않는다. 토큰을 가린 경로는 요청 로그에 있다.
   */
  @ExceptionHandler(NoResourceFoundException.class)
  public ResponseEntity<ApiErrorResponse> handleNoResourceFoundException(
      NoResourceFoundException ex, HttpServletRequest request) {
    log.warn("Resource not found: method={}", request.getMethod());

    String message = String.format("요청한 리소스를 찾을 수 없습니다: %s", request.getRequestURI());

    return ResponseEntity.status(HttpStatus.NOT_FOUND)
        .body(
            ApiErrorResponse.of(
                message,
                ApiErrorResponse.ErrorDetails.builder()
                    .code("RESOURCE_NOT_FOUND")
                    .field("path")
                    .rejectedValue(request.getRequestURI())
                    .build()));
  }

  /** 그 외 모든 예외 처리 */
  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiErrorResponse> handleGlobalException(Exception ex, WebRequest request) {
    log.error("Unexpected error occurred", ex);

    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(
            ApiErrorResponse.of(
                "서버 오류가 발생했습니다.",
                ApiErrorResponse.ErrorDetails.builder().code("INTERNAL_SERVER_ERROR").build()));
  }

  /** 디버그 모드 확인 local, dev 프로파일에서는 디버그 정보 포함 */
  private boolean isDebugMode() {
    return Arrays.asList(environment.getActiveProfiles()).contains("local")
        || Arrays.asList(environment.getActiveProfiles()).contains("dev")
        || Arrays.asList(environment.getActiveProfiles()).contains("test");
  }

  /** 로그에 남길 예외의 사본. 메시지 자리에 원래 예외의 종류를 넣고, 스택과 원인 예외는 그대로 옮긴다. */
  private static final class MessageOmittedException extends RuntimeException {

    private MessageOmittedException(Throwable original) {
      super(
          original.getClass().getName(),
          original.getCause() == null ? null : new MessageOmittedException(original.getCause()));
      setStackTrace(original.getStackTrace());
    }
  }
}
