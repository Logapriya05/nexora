package com.nexora.lists.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Every lookup is scoped to the owner, so another user's list id behaves like a missing list (404). */
public interface ShoppingListRepository extends JpaRepository<ShoppingList, Long> {

    @EntityGraph(attributePaths = {"items", "items.product"})
    Optional<ShoppingList> findByIdAndUserId(Long id, Long userId);

    @EntityGraph(attributePaths = {"items", "items.product"})
    List<ShoppingList> findByUserIdOrderByUpdatedAtDescIdDesc(Long userId);

    long countByUserId(Long userId);
}
