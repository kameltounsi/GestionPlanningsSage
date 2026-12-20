package com.gestionplanning.ecr;

import com.gestionplanning.action.EcrAction;
import com.gestionplanning.action.EcrActionRepository;
import com.gestionplanning.auth.AccessControlService;
import com.gestionplanning.user.AccountMailService;
import com.gestionplanning.user.AppUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class PhaseLaunchMailService {
    private static final Logger LOGGER = LoggerFactory.getLogger(PhaseLaunchMailService.class);
    private final EcrActionRepository actionRepository;
    private final AccessControlService accessControlService;
    private final AccountMailService mailService;

    public PhaseLaunchMailService(EcrActionRepository actionRepository, AccessControlService accessControlService,
                                  AccountMailService mailService) {
        this.actionRepository = actionRepository;
        this.accessControlService = accessControlService;
        this.mailService = mailService;
    }

    public void notifyPhaseLaunched(EcrRequest request, EcrStage previousStage) {
        EcrStage stage = request == null ? null : request.getCurrentStage();
        if (request == null || request.isArchived() || request.isClosureStatus() || stage == null
                || stage == previousStage || stage == EcrStage.CLOSED || stage == EcrStage.CANCELLED) return;
        Map<String, AppUser> recipients = new LinkedHashMap<>();
        Map<String, List<EcrAction>> assignments = new LinkedHashMap<>();
        for (EcrAction action : actionRepository.findByRequest_IdAndStageOrderByDeadlineAscIdAsc(request.getId(), stage)) {
            accessControlService.actionPilotFor(action).ifPresent(pilot -> {
                if (pilot.getEmail() == null || pilot.getEmail().trim().isEmpty()) return;
                String email = pilot.getEmail().trim().toLowerCase(Locale.ROOT);
                recipients.putIfAbsent(email, pilot);
                assignments.computeIfAbsent(email, key -> new ArrayList<>()).add(action);
            });
        }
        Runnable send = () -> recipients.forEach((email, pilot) -> {
            try {
                mailService.sendPhaseLaunchedEmail(request, stage, pilot, assignments.get(email));
            } catch (RuntimeException exception) {
                LOGGER.error("Unable to send phase launch email for request {} phase {} to {}",
                        request.getId(), stage, email, exception);
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }
}
