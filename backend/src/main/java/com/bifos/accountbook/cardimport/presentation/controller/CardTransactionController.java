package com.bifos.accountbook.cardimport.presentation.controller;

import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse;
import com.bifos.accountbook.cardimport.application.dto.PreviewCardTransactionsRequest;
import com.bifos.accountbook.cardimport.application.dto.RegisterCardTransactionsRequest;
import com.bifos.accountbook.cardimport.application.service.CardTransactionService;
import com.bifos.accountbook.shared.auth.LoginUser;
import com.bifos.accountbook.shared.auth.LoginUserDto;
import com.bifos.accountbook.shared.dto.ApiSuccessResponse;
import com.bifos.accountbook.shared.value.CustomUuid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "카드 거래 (Card Transaction)", description = "카드사 화면에서 읽은 거래를 가져오는 API")
@RestController
@RequestMapping("/api/v1/families/{familyUuid}/card-transactions")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class CardTransactionController {

  private final CardTransactionService cardTransactionService;

  @Operation(
      summary = "카드 거래 미리보기",
      description = "거래를 새 거래, 이미 있음, 같은 구매로 보임, 취소, 제외로 나눠 줍니다. 아무것도 저장하지 않습니다.")
  @ApiResponse(responseCode = "200", description = "분류 성공")
  @ApiResponse(responseCode = "400", description = "입력이 올바르지 않음")
  @ApiResponse(responseCode = "403", description = "가족 구성원이 아님")
  @PostMapping("/preview")
  public ResponseEntity<ApiSuccessResponse<CardTransactionsResponse>> preview(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @RequestBody PreviewCardTransactionsRequest request) {
    return ResponseEntity.ok(
        ApiSuccessResponse.of(
            cardTransactionService.preview(loginUser.userUuid(), familyUuid, request)));
  }

  @Operation(
      summary = "카드 거래 등록",
      description =
          "새 거래를 저장하고 이미 적은 기록에는 연결합니다. 같은 요청을 다시 보내도 한 번만 저장됩니다."
              + " 확실하지 않은 거래와 취소는 알리기만 하며, 사용자의 답은 resolutions 로 보냅니다.")
  @ApiResponse(responseCode = "200", description = "등록 성공")
  @ApiResponse(responseCode = "400", description = "입력이 올바르지 않음")
  @ApiResponse(responseCode = "403", description = "가족 구성원이 아님")
  @ApiResponse(responseCode = "409", description = "같은 거래가 그 사이 저장됨. 같은 내용으로 다시 요청")
  @PostMapping
  public ResponseEntity<ApiSuccessResponse<CardTransactionsResponse>> register(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @RequestBody RegisterCardTransactionsRequest request) {
    return ResponseEntity.ok(
        ApiSuccessResponse.of(
            cardTransactionService.register(loginUser.userUuid(), familyUuid, request)));
  }
}
