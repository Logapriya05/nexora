package com.nexora.lists.domain;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Every lookup is scoped to the owner, so another user's list id behaves like a missing list (404). */
public interface ShoppingListRepository extends JpaRepository<ShoppingList, Long> {

    @EntityGraph(attributePaths = {"items", "items.product"})
    Optional<ShoppingList> findByIdAndUserId(Long id, Long userId);

    /** SELECT ... FOR UPDATE, without the items: they are read after the lock, so they are up to date. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from ShoppingList l where l.id = :id and l.userId = :userId")
    Optional<ShoppingList> findByIdAndUserIdForUpdate(@Param("id") Long id, @Param("userId") Long userId);

    @EntityGraph(attributePaths = {"items", "items.product"})
    List<ShoppingList> findByUserIdOrderByUpdatedAtDescIdDesc(Long userId);

    long countByUserId(Long userId);
}
