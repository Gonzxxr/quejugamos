package com.gonza.quejugamos.identity;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LinkedAccountRepository extends JpaRepository<LinkedAccount, Long> {

    Optional<LinkedAccount> findByProviderAndExternalId(Provider provider, String externalId);

    Optional<LinkedAccount> findFirstByUserIdAndProvider(Long userId, Provider provider);

    List<LinkedAccount> findByUserId(Long userId);
}
