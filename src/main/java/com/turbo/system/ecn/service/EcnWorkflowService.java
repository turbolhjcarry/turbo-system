package com.turbo.system.ecn.service;

import com.turbo.system.common.error.BusinessException;
import com.turbo.system.common.error.ErrorCode;
import com.turbo.system.common.security.UserPrincipal;
import com.turbo.system.ecn.dto.EcnResponse;
import com.turbo.system.ecn.dto.EcnTransitionRequest;
import com.turbo.system.ecn.entity.Ecn;
import com.turbo.system.ecn.entity.EcnEvent;
import com.turbo.system.ecn.entity.EcnState;
import com.turbo.system.ecn.entity.EcnTransition;
import com.turbo.system.ecn.repository.EcnRepository;
import com.turbo.system.ecn.repository.EcnTransitionRepository;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EcnWorkflowService {

    private record TransitionRule(EcnState from, EcnState to) {
    }

    private static final Map<EcnEvent, TransitionRule> RULES = Map.of(
            EcnEvent.SUBMIT, new TransitionRule(EcnState.DRAFT, EcnState.SUBMITTED),
            EcnEvent.ASSIGN_REVIEW, new TransitionRule(EcnState.SUBMITTED, EcnState.REVIEWING),
            EcnEvent.APPROVE, new TransitionRule(EcnState.REVIEWING, EcnState.APPROVED),
            EcnEvent.REJECT, new TransitionRule(EcnState.REVIEWING, EcnState.REJECTED),
            EcnEvent.IMPLEMENT, new TransitionRule(EcnState.APPROVED, EcnState.IMPLEMENTED),
            EcnEvent.REOPEN, new TransitionRule(EcnState.REJECTED, EcnState.DRAFT));

    private final EcnRepository ecnRepository;
    private final EcnTransitionRepository transitionRepository;
    private final UserRepository userRepository;
    private final EcnService ecnService;

    @Transactional
    public EcnResponse transition(Long id, EcnTransitionRequest request, UserPrincipal actor) {
        Ecn ecn = ecnRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.ECN_NOT_FOUND, "变更单不存在: id=" + id));
        EcnEvent event = request.event();
        TransitionRule rule = RULES.get(event);
        if (rule == null || ecn.getState() != rule.from()) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "当前状态 " + ecn.getState() + " 不允许事件 " + event);
        }

        switch (event) {
            case SUBMIT, REOPEN -> requireRequesterOrAdmin(ecn, actor);
            case ASSIGN_REVIEW -> requireAdmin(actor);
            case APPROVE, REJECT -> requireAssigneeOrAdmin(ecn, actor);
            case IMPLEMENT -> requireAdminOrEngineer(actor);
        }

        Instant now = Instant.now();
        if (event == EcnEvent.ASSIGN_REVIEW) {
            User assignee = resolveAssignee(request.assigneeId());
            ecn.setAssigneeId(assignee.getId());
            ecn.setAssigneeName(displayNameOf(assignee));
        }

        ecn.setState(rule.to());
        switch (event) {
            case SUBMIT -> ecn.setSubmittedAt(now);
            case APPROVE, REJECT -> ecn.setDecidedAt(now);
            case IMPLEMENT -> ecn.setImplementedAt(now);
            case REOPEN -> {
                ecn.setAssigneeId(null);
                ecn.setAssigneeName(null);
            }
            default -> {
            }
        }
        ecnRepository.save(ecn);

        EcnTransition transition = new EcnTransition();
        transition.setEcnId(ecn.getId());
        transition.setFromState(rule.from());
        transition.setToState(rule.to());
        transition.setEvent(event);
        transition.setActor(actor.username());
        transition.setRemark(request.remark());
        transition.setCreatedAt(now);
        transitionRepository.save(transition);

        return ecnService.get(ecn.getId());
    }

    private User resolveAssignee(Long assigneeId) {
        if (assigneeId == null) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "指派评审必须提供 assigneeId");
        }
        User user = userRepository.findById(assigneeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "指派人不存在: id=" + assigneeId));
        if (!user.isEnabled()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "指派人已被禁用");
        }
        return user;
    }

    private void requireRequesterOrAdmin(Ecn ecn, UserPrincipal actor) {
        if (!actor.isAdmin() && !Objects.equals(ecn.getRequesterId(), actor.id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅申请人或管理员可以执行该操作");
        }
    }

    private void requireAdmin(UserPrincipal actor) {
        if (!actor.isAdmin()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅管理员可以执行该操作");
        }
    }

    private void requireAssigneeOrAdmin(Ecn ecn, UserPrincipal actor) {
        if (!actor.isAdmin() && !Objects.equals(ecn.getAssigneeId(), actor.id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅当前指派人或管理员可以执行该操作");
        }
    }

    private void requireAdminOrEngineer(UserPrincipal actor) {
        if (actor.role() != Role.ADMIN && actor.role() != Role.ENGINEER) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅管理员或工程师可以执行该操作");
        }
    }

    private String displayNameOf(User user) {
        String displayName = user.getDisplayName();
        return displayName == null || displayName.isBlank() ? user.getUsername() : displayName;
    }
}
