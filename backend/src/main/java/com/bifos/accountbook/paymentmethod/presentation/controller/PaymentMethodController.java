package com.bifos.accountbook.paymentmethod.presentation.controller;

import com.bifos.accountbook.paymentmethod.application.dto.AddPaymentMethodResponse;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodRequest;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodResponse;
import com.bifos.accountbook.paymentmethod.application.service.PaymentMethodService;
import com.bifos.accountbook.shared.auth.LoginUser;
import com.bifos.accountbook.shared.auth.LoginUserDto;
import com.bifos.accountbook.shared.dto.ApiSuccessResponse;
import com.bifos.accountbook.shared.value.CustomUuid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "결제수단 (Payment Method)", description = "가족이 함께 쓰는 결제수단 관리 API")
@RestController
@RequestMapping("/api/v1/families/{familyUuid}/payment-methods")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class PaymentMethodController {

  private final PaymentMethodService paymentMethodService;

  @Operation(summary = "결제수단 목록 조회", description = "가족의 활성 결제수단을 이름순으로 조회합니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping
  public ResponseEntity<ApiSuccessResponse<List<PaymentMethodResponse>>> getPaymentMethods(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid) {
    return ResponseEntity.ok(
        ApiSuccessResponse.of(
            paymentMethodService.getPaymentMethods(loginUser.userUuid(), familyUuid)));
  }

  @Operation(
      summary = "결제수단 추가",
      description = "같은 이름의 결제수단이 있으면 그것을 주고, 삭제한 것만 있으면 되살립니다. 없으면 새로 만듭니다.")
  @ApiResponse(responseCode = "200", description = "이미 있는 결제수단을 주거나 되살림")
  @ApiResponse(responseCode = "201", description = "새로 만듦")
  @ApiResponse(responseCode = "400", description = "입력이 올바르지 않음")
  @PostMapping
  public ResponseEntity<ApiSuccessResponse<AddPaymentMethodResponse>> addPaymentMethod(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @Valid @RequestBody PaymentMethodRequest request) {
    AddPaymentMethodResponse response =
        paymentMethodService.addPaymentMethod(loginUser.userUuid(), familyUuid, request);
    if (response.isCreated()) {
      return ResponseEntity.status(HttpStatus.CREATED)
          .body(ApiSuccessResponse.of("결제수단이 추가되었습니다", response));
    }
    return ResponseEntity.ok(ApiSuccessResponse.of("이미 있는 결제수단입니다", response));
  }

  @Operation(summary = "결제수단 이름 변경", description = "이름을 바꿉니다. 지난 지출에도 새 이름이 보입니다.")
  @ApiResponse(responseCode = "200", description = "변경 성공")
  @ApiResponse(responseCode = "404", description = "결제수단을 찾을 수 없음")
  @ApiResponse(responseCode = "409", description = "같은 이름의 다른 결제수단이 있음")
  @PutMapping("/{paymentMethodUuid}")
  public ResponseEntity<ApiSuccessResponse<PaymentMethodResponse>> renamePaymentMethod(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @Parameter(description = "결제수단 UUID") @PathVariable CustomUuid paymentMethodUuid,
      @Valid @RequestBody PaymentMethodRequest request) {
    PaymentMethodResponse response =
        paymentMethodService.renamePaymentMethod(
            loginUser.userUuid(), familyUuid, paymentMethodUuid, request);
    return ResponseEntity.ok(ApiSuccessResponse.of("결제수단 이름이 변경되었습니다", response));
  }

  @Operation(summary = "결제수단 삭제", description = "새로 고를 수 없게 합니다. 지난 지출에는 이름이 남습니다.")
  @ApiResponse(responseCode = "200", description = "삭제 성공")
  @ApiResponse(responseCode = "404", description = "결제수단을 찾을 수 없음")
  @DeleteMapping("/{paymentMethodUuid}")
  public ResponseEntity<ApiSuccessResponse<Void>> deletePaymentMethod(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @Parameter(description = "결제수단 UUID") @PathVariable CustomUuid paymentMethodUuid) {
    paymentMethodService.deletePaymentMethod(loginUser.userUuid(), familyUuid, paymentMethodUuid);
    return ResponseEntity.ok(ApiSuccessResponse.of("결제수단이 삭제되었습니다", null));
  }
}
