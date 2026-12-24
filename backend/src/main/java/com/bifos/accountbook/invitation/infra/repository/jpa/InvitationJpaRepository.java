package com.bifos.accountbook.invitation.infra.repository.jpa;

import com.bifos.accountbook.invitation.domain.entity.Invitation;
import com.bifos.accountbook.invitation.domain.value.InvitationStatus;
import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Invitation JPA Repository Spring Data JPA 인터페이스 (Infrastructure Layer) */
public interface InvitationJpaRepository extends JpaRepository<Invitation, Long> {

  Optional<Invitation> findByToken(String token);

  Optional<Invitation> findByUuid(CustomUuid uuid);

  @Query(
      "SELECT i FROM Invitation i WHERE i.familyUuid = :familyUuid AND i.status = :status AND i.expiresAt > :now")
  List<Invitation> findActiveByFamilyUuid(
      @Param("familyUuid") CustomUuid familyUuid,
      @Param("status") InvitationStatus status,
      @Param("now") LocalDateTime now);

  @Query(
      "SELECT i FROM Invitation i WHERE i.token = :token AND i.status = :status AND i.expiresAt > :now")
  Optional<Invitation> findValidByToken(
      @Param("token") String token,
      @Param("status") InvitationStatus status,
      @Param("now") LocalDateTime now);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "SELECT i FROM Invitation i WHERE i.token = :token AND i.status = :status AND i.expiresAt > :now")
  Optional<Invitation> lockValidByToken(
      @Param("token") String token,
      @Param("status") InvitationStatus status,
      @Param("now") LocalDateTime now);
}
