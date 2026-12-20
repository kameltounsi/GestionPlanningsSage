package com.gestionplanning.ecr;

import com.gestionplanning.action.EcrAction;
import com.gestionplanning.action.EcrActionRepository;
import com.gestionplanning.auth.AccessControlService;
import com.gestionplanning.user.AccountMailService;
import com.gestionplanning.user.AppUser;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import static org.mockito.Mockito.*;

class PhaseLaunchMailServiceTest {
    private final EcrActionRepository actions = mock(EcrActionRepository.class);
    private final AccessControlService access = mock(AccessControlService.class);
    private final AccountMailService mail = mock(AccountMailService.class);
    private final PhaseLaunchMailService service = new PhaseLaunchMailService(actions, access, mail);

    @Test
    void firstLaunchGroupsOnlyCurrentPhaseActionsByPilotEmail() {
        EcrRequest request = new EcrRequest();
        request.setCurrentStage(EcrStage.FEASIBILITY_VALIDATION);
        EcrAction first = new EcrAction(), second = new EcrAction(), third = new EcrAction();
        AppUser pilot = pilot("pilot@example.com"), other = pilot("other@example.com");
        when(actions.findByRequest_IdAndStageOrderByDeadlineAscIdAsc(null, request.getCurrentStage()))
                .thenReturn(Arrays.asList(first, second, third));
        when(access.actionPilotFor(first)).thenReturn(Optional.of(pilot));
        when(access.actionPilotFor(second)).thenReturn(Optional.of(pilot));
        when(access.actionPilotFor(third)).thenReturn(Optional.of(other));
        service.notifyPhaseLaunched(request, null);
        verify(mail).sendPhaseLaunchedEmail(request, request.getCurrentStage(), pilot, Arrays.asList(first, second));
        verify(mail).sendPhaseLaunchedEmail(request, request.getCurrentStage(), other, Collections.singletonList(third));
        verifyNoMoreInteractions(mail);
    }

    @Test
    void transitionWaitsForCommitAndOneFailedRecipientDoesNotBlockOthers() {
        EcrRequest request = new EcrRequest();
        request.setCurrentStage(EcrStage.PROJECT_MANAGEMENT);
        EcrAction first = new EcrAction(), second = new EcrAction();
        AppUser pilot = pilot("pilot@example.com"), other = pilot("other@example.com");
        when(actions.findByRequest_IdAndStageOrderByDeadlineAscIdAsc(null, request.getCurrentStage()))
                .thenReturn(Arrays.asList(first, second));
        when(access.actionPilotFor(first)).thenReturn(Optional.of(pilot));
        when(access.actionPilotFor(second)).thenReturn(Optional.of(other));
        doThrow(new IllegalStateException("SMTP unavailable")).when(mail)
                .sendPhaseLaunchedEmail(request, request.getCurrentStage(), pilot, Collections.singletonList(first));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.notifyPhaseLaunched(request, EcrStage.FEASIBILITY_VALIDATION);
            verifyNoInteractions(mail);
            for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                synchronization.afterCommit();
            }
            verify(mail).sendPhaseLaunchedEmail(request, request.getCurrentStage(), other, Collections.singletonList(second));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void unchangedClosedAndCancelledPhasesDoNotSendMail() {
        EcrRequest request = new EcrRequest();
        for (EcrStage stage : new EcrStage[]{EcrStage.FEASIBILITY_VALIDATION, EcrStage.CLOSED, EcrStage.CANCELLED}) {
            request.setCurrentStage(stage);
            service.notifyPhaseLaunched(request, stage == EcrStage.FEASIBILITY_VALIDATION ? stage : null);
        }
        verifyNoInteractions(actions, mail);
    }

    private AppUser pilot(String email) {
        AppUser pilot = new AppUser();
        pilot.setEmail(email);
        return pilot;
    }
}
