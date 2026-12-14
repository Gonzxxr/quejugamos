package com.gonza.quejugamos.auth;

import com.gonza.quejugamos.identity.AppUser;
import com.gonza.quejugamos.identity.AppUserRepository;
import com.gonza.quejugamos.identity.LinkedAccount;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.ingestion.SyncJobQueue;
import com.gonza.quejugamos.ingestion.SyncJobType;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("web")
public class AuthService {

    private final AppUserRepository users;
    private final LinkedAccountRepository linkedAccounts;
    private final SyncJobQueue queue;

    public AuthService(AppUserRepository users, LinkedAccountRepository linkedAccounts, SyncJobQueue queue) {
        this.users = users;
        this.linkedAccounts = linkedAccounts;
        this.queue = queue;
    }

    /**
     * Devuelve el usuario de ese Steam ID, creandolo la primera vez. Al crearlo se encola la
     * sincronizacion de su biblioteca para que ya este cargada cuando termine de entrar a la app.
     */
    @Transactional
    public long loginWithSteam(String steamId) {
        return linkedAccounts.findByProviderAndExternalId(Provider.STEAM, steamId)
                .map(LinkedAccount::getUserId)
                .orElseGet(() -> register(steamId));
    }

    private long register(String steamId) {
        // El nombre real de Steam se trae despues; mientras tanto, uno neutro.
        AppUser user = users.save(new AppUser("Jugador " + steamId.substring(steamId.length() - 4)));
        LinkedAccount account = linkedAccounts.save(new LinkedAccount(user.getId(), Provider.STEAM, steamId));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, account.getId(), SyncJobQueue.PRIORITY_INTERACTIVE);
        return user.getId();
    }
}
