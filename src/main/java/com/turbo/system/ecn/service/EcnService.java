package com.turbo.system.ecn.service;

import com.turbo.system.common.api.PageResponse;
import com.turbo.system.common.error.BusinessException;
import com.turbo.system.common.error.ErrorCode;
import com.turbo.system.common.security.UserPrincipal;
import com.turbo.system.ecn.dto.EcnCreateRequest;
import com.turbo.system.ecn.dto.EcnItemRequest;
import com.turbo.system.ecn.dto.EcnItemResponse;
import com.turbo.system.ecn.dto.EcnResponse;
import com.turbo.system.ecn.dto.EcnSummaryResponse;
import com.turbo.system.ecn.dto.EcnTransitionResponse;
import com.turbo.system.ecn.dto.EcnUpdateRequest;
import com.turbo.system.ecn.entity.Ecn;
import com.turbo.system.ecn.entity.EcnAffectedItem;
import com.turbo.system.ecn.entity.EcnPriority;
import com.turbo.system.ecn.entity.EcnState;
import com.turbo.system.ecn.entity.EcnTransition;
import com.turbo.system.ecn.repository.EcnAffectedItemRepository;
import com.turbo.system.ecn.repository.EcnRepository;
import com.turbo.system.ecn.repository.EcnTransitionRepository;
import com.turbo.system.part.entity.Part;
import com.turbo.system.part.repository.PartRepository;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EcnService {

    private final EcnRepository ecnRepository;
    private final EcnAffectedItemRepository affectedItemRepository;
    private final EcnTransitionRepository transitionRepository;
    private final PartRepository partRepository;
    private final EcnCodeGenerator codeGenerator;

    @Transactional
    public EcnResponse create(EcnCreateRequest request, UserPrincipal actor) {
        validateItems(request.items());
        ensurePartsExist(request.items());

        Ecn ecn = new Ecn();
        ecn.setCode(codeGenerator.nextCode());
        ecn.setTitle(request.title().trim());
        ecn.setDescription(request.description());
        ecn.setPriority(request.priority() == null ? EcnPriority.NORMAL : request.priority());
        ecn.setState(EcnState.DRAFT);
        ecn.setRequesterId(actor.id());
        ecn.setRequesterName(actor.username());
        ecnRepository.save(ecn);
        saveItems(ecn.getId(), request.items());
        return toDetail(ecn);
    }

    @Transactional(readOnly = true)
    public EcnResponse get(Long id) {
        return toDetail(requireEcn(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<EcnSummaryResponse> search(EcnState state, EcnPriority priority, String keyword,
            Long requesterId, int page, int size) {
        Specification<Ecn> spec = (root, query, cb) -> cb.conjunction();
        if (state != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("state"), state));
        }
        if (priority != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("priority"), priority));
        }
        if (requesterId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("requesterId"), requesterId));
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("code")), like),
                    cb.like(cb.lower(root.get("title")), like)));
        }
        int safeSize = size <= 0 ? 20 : Math.min(size, 200);
        Pageable pageable = PageRequest.of(Math.max(page, 0), safeSize, Sort.by(Sort.Direction.DESC, "id"));
        return PageResponse.of(ecnRepository.findAll(spec, pageable), this::toSummary);
    }

    @Transactional
    public EcnResponse update(Long id, EcnUpdateRequest request, UserPrincipal actor) {
        Ecn ecn = requireEcn(id);
        if (!actor.isAdmin() && !Objects.equals(ecn.getRequesterId(), actor.id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅申请人或管理员可以修改变更单");
        }
        if (ecn.getState() != EcnState.DRAFT) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "当前状态 " + ecn.getState() + " 不允许修改");
        }
        validateItems(request.items());
        ensurePartsExist(request.items());

        ecn.setTitle(request.title().trim());
        ecn.setDescription(request.description());
        if (request.priority() != null) {
            ecn.setPriority(request.priority());
        }
        ecnRepository.save(ecn);

        affectedItemRepository.deleteByEcnId(id);
        affectedItemRepository.flush();
        saveItems(id, request.items());
        return toDetail(ecn);
    }

    private Ecn requireEcn(Long id) {
        return ecnRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.ECN_NOT_FOUND, "变更单不存在: id=" + id));
    }

    private void validateItems(List<EcnItemRequest> items) {
        if (items == null || items.isEmpty()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "至少需要一个受影响物料");
        }
        Set<Long> seen = new HashSet<>();
        for (EcnItemRequest item : items) {
            if (!seen.add(item.partId())) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "受影响物料重复: partId=" + item.partId());
            }
        }
    }

    private void ensurePartsExist(List<EcnItemRequest> items) {
        List<Long> partIds = items.stream().map(EcnItemRequest::partId).distinct().toList();
        Set<Long> existing = partRepository.findAllById(partIds).stream()
                .map(Part::getId)
                .collect(Collectors.toSet());
        for (Long partId : partIds) {
            if (!existing.contains(partId)) {
                throw new BusinessException(ErrorCode.PART_NOT_FOUND, "物料不存在: id=" + partId);
            }
        }
    }

    private void saveItems(Long ecnId, List<EcnItemRequest> items) {
        List<EcnAffectedItem> entities = items.stream().map(item -> {
            EcnAffectedItem entity = new EcnAffectedItem();
            entity.setEcnId(ecnId);
            entity.setPartId(item.partId());
            entity.setChangeType(item.changeType());
            entity.setNote(item.note());
            return entity;
        }).toList();
        affectedItemRepository.saveAll(entities);
    }

    private EcnResponse toDetail(Ecn ecn) {
        return new EcnResponse(ecn.getId(), ecn.getCode(), ecn.getTitle(), ecn.getDescription(),
                ecn.getState(), ecn.getPriority(), ecn.getRequesterId(), ecn.getRequesterName(),
                ecn.getAssigneeId(), ecn.getAssigneeName(), ecn.getSubmittedAt(), ecn.getDecidedAt(),
                ecn.getImplementedAt(), ecn.getCreatedAt(), ecn.getUpdatedAt(), ecn.getVersion(),
                buildItems(ecn.getId()), buildTransitions(ecn.getId()));
    }

    private EcnSummaryResponse toSummary(Ecn ecn) {
        return new EcnSummaryResponse(ecn.getId(), ecn.getCode(), ecn.getTitle(), ecn.getState(),
                ecn.getPriority(), ecn.getRequesterId(), ecn.getRequesterName(), ecn.getAssigneeId(),
                ecn.getAssigneeName(), ecn.getSubmittedAt(), ecn.getDecidedAt(), ecn.getImplementedAt(),
                ecn.getCreatedAt(), ecn.getUpdatedAt());
    }

    private List<EcnItemResponse> buildItems(Long ecnId) {
        List<EcnAffectedItem> items = affectedItemRepository.findByEcnId(ecnId);
        if (items.isEmpty()) {
            return List.of();
        }
        Map<Long, Part> parts = partRepository.findAllById(
                        items.stream().map(EcnAffectedItem::getPartId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Part::getId, Function.identity()));
        return items.stream()
                .sorted(Comparator.comparing(EcnAffectedItem::getId))
                .map(item -> {
                    Part part = parts.get(item.getPartId());
                    return new EcnItemResponse(item.getId(), item.getPartId(),
                            part == null ? null : part.getPartNumber(),
                            part == null ? null : part.getName(),
                            item.getChangeType(), item.getNote());
                })
                .toList();
    }

    private List<EcnTransitionResponse> buildTransitions(Long ecnId) {
        return transitionRepository.findByEcnIdOrderByCreatedAtAsc(ecnId).stream()
                .sorted(Comparator.comparing(EcnTransition::getCreatedAt).thenComparing(EcnTransition::getId))
                .map(t -> new EcnTransitionResponse(t.getId(), t.getFromState(), t.getToState(),
                        t.getEvent(), t.getActor(), t.getRemark(), t.getCreatedAt()))
                .toList();
    }
}
