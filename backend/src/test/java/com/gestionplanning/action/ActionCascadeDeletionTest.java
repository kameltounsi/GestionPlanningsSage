package com.gestionplanning.action;

import org.junit.jupiter.api.Test;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActionCascadeDeletionTest {
    @Test
    void collectsAllBranchesAndNestedChildrenWithoutFollowingCycles() throws Exception {
        EcrActionController controller = mock(EcrActionController.class, CALLS_REAL_METHODS);
        EcrActionRepository repository = mock(EcrActionRepository.class);
        Field repositoryField = EcrActionController.class.getDeclaredField("actionRepository");
        repositoryField.setAccessible(true);
        repositoryField.set(controller, repository);
        EcrAction root = action(1L), child = action(2L), grandchild = action(3L), branch = action(4L);
        when(repository.findByDependsOnActionId(1L)).thenReturn(Arrays.asList(child, branch));
        when(repository.findByDependsOnActionId(2L)).thenReturn(Collections.singletonList(grandchild));
        when(repository.findByDependsOnActionId(3L)).thenReturn(Collections.singletonList(root));
        Method collect = EcrActionController.class.getDeclaredMethod("collectActionSubtree", EcrAction.class);
        collect.setAccessible(true);
        assertEquals(Arrays.asList(root, child, branch, grandchild), collect.invoke(controller, root));
        for (long id = 1; id <= 4; id++) verify(repository).findByDependsOnActionId(id);
    }

    @Test
    void privilegedRolesCanDeleteCriticalCompletedActionsOnClosedRequests() throws Exception {
        EcrActionController controller = mock(EcrActionController.class, CALLS_REAL_METHODS);
        com.gestionplanning.auth.AccessControlService access =
                new com.gestionplanning.auth.AccessControlService(null, null, null);
        Field accessField = EcrActionController.class.getDeclaredField("accessControlService");
        accessField.setAccessible(true);
        accessField.set(controller, access);
        Method permission = EcrActionController.class.getDeclaredMethod("canDeleteAction",
                com.gestionplanning.user.AppUser.class, EcrAction.class);
        permission.setAccessible(true);
        com.gestionplanning.ecr.EcrRequest request = new com.gestionplanning.ecr.EcrRequest();
        request.setCurrentStage(com.gestionplanning.ecr.EcrStage.CLOSED);
        EcrAction action = action(1L);
        action.setRequest(request);
        action.setCriticality("1");
        action.setStatus(ActionStatus.DONE);
        com.gestionplanning.user.AppUser user = new com.gestionplanning.user.AppUser();
        for (String role : new String[]{"ADMIN", "ENGINEERING_MANAGER", "ADMIN;ENGINEERING_MANAGER", "Engineering Manager"}) {
            user.setRole(role);
            assertEquals(true, permission.invoke(controller, user, action), role);
        }
        user.setRole("MANAGER");
        assertEquals(false, permission.invoke(controller, user, action));
    }

    private EcrAction action(Long id) throws Exception {
        EcrAction action = new EcrAction();
        Field field = EcrAction.class.getDeclaredField("id");
        field.setAccessible(true);
        field.set(action, id);
        return action;
    }
}
