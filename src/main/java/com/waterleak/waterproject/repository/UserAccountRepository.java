package com.waterleak.waterproject.repository;

import com.waterleak.waterproject.model.UserAccount;
import com.waterleak.waterproject.model.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    List<UserAccount> findAllByRoleOrderByNameAsc(UserRole role);
}
