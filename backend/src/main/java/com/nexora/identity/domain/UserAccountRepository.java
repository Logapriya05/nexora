package com.nexora.identity.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    @EntityGraph(attributePaths = "roles")
    Optional<UserAccount> findByEmail(String email);

    @EntityGraph(attributePaths = "roles")
    Optional<UserAccount> findWithRolesById(Long id);

    boolean existsByEmail(String email);

    /** The entity graph is left out on purpose: it would load every row to page over a collection. */
    @Query("""
            select u from UserAccount u
            where (lower(u.email) like concat('%', :text, '%') or lower(u.displayName) like concat('%', :text, '%'))
              and (:role is null or :role member of u.roles)
            """)
    Page<UserAccount> search(@Param("text") String text, @Param("role") Role role, Pageable page);

    /** Changes to administrators take turns. */
    @Query(nativeQuery = true, value = "select user_id from user_roles where role = 'ADMIN' order by user_id for update")
    List<Long> lockAdministrators();
}
