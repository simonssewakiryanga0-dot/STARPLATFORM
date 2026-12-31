package com.starplatform.modules.users.repository;

import com.starplatform.modules.users.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByUsernameIgnoreCase(String username);

    @Query("""
            SELECT u FROM User u
            WHERE LOWER(u.email) = LOWER(:identifier)
               OR (u.username IS NOT NULL AND LOWER(u.username) = LOWER(:identifier))
               OR (u.phoneNumber IS NOT NULL AND u.phoneNumber = :identifier)
            """)
    Optional<User> findByIdentifier(@Param("identifier") String identifier);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, UUID id);

    boolean existsByUsernameIgnoreCase(String username);
}
