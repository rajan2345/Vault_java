package com.filevault.modules.file.repository;

import com.filevault.modules.file.entity.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for looking up {@link IdempotencyKey} records
 * during file upload retry handling.
 */
@Repository
public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, UUID> {

    /**
     * Finds an existing idempotency record scoped to a specific user and key.
     *
     * @param userId         UUID of the authenticated user
     * @param idempotencyKey client-supplied {@code Idempotency-Key} header value
     * @return matching {@link IdempotencyKey} if this request was already processed
     */
    Optional<IdempotencyKey> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
}