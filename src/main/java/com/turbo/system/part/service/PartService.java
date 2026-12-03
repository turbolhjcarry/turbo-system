package com.turbo.system.part.service;

import com.turbo.system.common.audit.Audited;
import com.turbo.system.common.error.BusinessException;
import com.turbo.system.common.error.ErrorCode;
import com.turbo.system.common.security.SecurityUtils;
import com.turbo.system.common.security.UserPrincipal;
import com.turbo.system.part.dto.PartCreateRequest;
import com.turbo.system.part.dto.PartResponse;
import com.turbo.system.part.dto.PartRevisionRequest;
import com.turbo.system.part.dto.PartRevisionResponse;
import com.turbo.system.part.dto.PartUpdateRequest;
import com.turbo.system.part.entity.LifecycleState;
import com.turbo.system.part.entity.Part;
import com.turbo.system.part.entity.PartRevision;
import com.turbo.system.part.repository.PartRepository;
import com.turbo.system.part.repository.PartRevisionRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class PartService {

    private static final String CACHE_PART_DETAIL = "partDetail";
    private static final String DEFAULT_UNIT = "PCS";
    private static final int MAX_PAGE_SIZE = 100;

    private static final Map<LifecycleState, Set<LifecycleState>> ALLOWED_TRANSITIONS = Map.of(
            LifecycleState.DRAFT, Set.of(LifecycleState.IN_WORK),
            LifecycleState.IN_WORK, Set.of(LifecycleState.RELEASED, LifecycleState.DRAFT),
            LifecycleState.RELEASED, Set.of(LifecycleState.OBSOLETE),
            LifecycleState.OBSOLETE, Set.of());

    private final PartRepository partRepository;
    private final PartRevisionRepository partRevisionRepository;

    @Transactional
    @Audited(action = "PART_CREATE", entityType = "PART")
    public PartResponse create(PartCreateRequest request) {
        if (partRepository.existsByPartNumber(request.partNumber())) {
            throw new BusinessException(ErrorCode.PART_NUMBER_TAKEN,
                    "物料编码已存在: " + request.partNumber());
        }

        Part part = new Part();
        part.setPartNumber(request.partNumber());
        part.setName(request.name());
        part.setCategory(request.category());
        part.setDescription(request.description());
        part.setUnit(StringUtils.hasText(request.unit()) ? request.unit() : DEFAULT_UNIT);
        part.setLifecycleState(LifecycleState.DRAFT);
        part.setCurrentRevision("A");
        part.setOwnerId(SecurityUtils.currentUserOrNull().map(UserPrincipal::id).orElse(null));
        Part saved = partRepository.save(part);

        PartRevision revision = new PartRevision();
        revision.setPartId(saved.getId());
        revision.setRevision(saved.getCurrentRevision());
        revision.setState(LifecycleState.DRAFT);
        partRevisionRepository.save(revision);

        return PartResponse.from(saved);
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CACHE_PART_DETAIL, key = "#id")
    public PartResponse getById(Long id) {
        return PartResponse.from(requirePart(id));
    }

    @Transactional(readOnly = true)
    public PartResponse getByPartNumber(String partNumber) {
        Part part = partRepository.findByPartNumber(partNumber)
                .orElseThrow(() -> new BusinessException(ErrorCode.PART_NOT_FOUND,
                        "物料不存在: " + partNumber));
        return PartResponse.from(part);
    }

    @Transactional(readOnly = true)
    public Page<PartResponse> search(String keyword, LifecycleState state, String category,
                                     int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "id"));
        return partRepository.findAll(buildSpecification(keyword, state, category), pageable)
                .map(PartResponse::from);
    }

    @Transactional
    @CacheEvict(cacheNames = CACHE_PART_DETAIL, key = "#id")
    @Audited(action = "PART_UPDATE", entityType = "PART")
    public PartResponse update(Long id, PartUpdateRequest request) {
        Part part = requirePart(id);
        if (!part.isEditable()) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "当前状态不允许修改: " + part.getLifecycleState());
        }
        if (StringUtils.hasText(request.name())) {
            part.setName(request.name());
        }
        if (StringUtils.hasText(request.category())) {
            part.setCategory(request.category());
        }
        if (request.description() != null) {
            part.setDescription(request.description());
        }
        if (StringUtils.hasText(request.unit())) {
            part.setUnit(request.unit());
        }
        return PartResponse.from(partRepository.save(part));
    }

    @Transactional
    @CacheEvict(cacheNames = CACHE_PART_DETAIL, key = "#id")
    @Audited(action = "PART_TRANSITION", entityType = "PART")
    public PartResponse transition(Long id, LifecycleState targetState) {
        Part part = requirePart(id);
        LifecycleState current = part.getLifecycleState();
        if (!ALLOWED_TRANSITIONS.getOrDefault(current, Set.of()).contains(targetState)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "不允许的状态流转: " + current + " -> " + targetState);
        }
        part.setLifecycleState(targetState);
        Part saved = partRepository.save(part);
        if (targetState == LifecycleState.RELEASED) {
            releaseCurrentRevision(saved);
        }
        return PartResponse.from(saved);
    }

    @Transactional
    @CacheEvict(cacheNames = CACHE_PART_DETAIL, key = "#id")
    @Audited(action = "PART_REVISE", entityType = "PART")
    public PartResponse revise(Long id, PartRevisionRequest request) {
        Part part = requirePart(id);
        String nextRevision = nextRevision(part.getCurrentRevision());
        if (partRevisionRepository.existsByPartIdAndRevision(id, nextRevision)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "版本已存在: " + nextRevision);
        }

        PartRevision revision = new PartRevision();
        revision.setPartId(part.getId());
        revision.setRevision(nextRevision);
        revision.setState(LifecycleState.IN_WORK);
        revision.setChangeReason(request == null ? null : request.changeReason());
        partRevisionRepository.save(revision);

        part.setCurrentRevision(nextRevision);
        part.setLifecycleState(LifecycleState.IN_WORK);
        return PartResponse.from(partRepository.save(part));
    }

    @Transactional(readOnly = true)
    public List<PartRevisionResponse> revisions(Long partId) {
        requirePart(partId);
        return partRevisionRepository.findByPartIdOrderByCreatedAtDesc(partId).stream()
                .map(PartRevisionResponse::from)
                .toList();
    }

    private void releaseCurrentRevision(Part part) {
        List<PartRevision> revisions = partRevisionRepository
                .findByPartIdOrderByCreatedAtDesc(part.getId());
        for (PartRevision revision : revisions) {
            if (revision.getRevision().equals(part.getCurrentRevision())) {
                revision.setState(LifecycleState.RELEASED);
                revision.setReleasedAt(Instant.now());
                partRevisionRepository.save(revision);
                return;
            }
        }
        PartRevision created = new PartRevision();
        created.setPartId(part.getId());
        created.setRevision(part.getCurrentRevision());
        created.setState(LifecycleState.RELEASED);
        created.setReleasedAt(Instant.now());
        partRevisionRepository.save(created);
    }

    private Part requirePart(Long id) {
        return partRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PART_NOT_FOUND,
                        "物料不存在: id=" + id));
    }

    static String nextRevision(String current) {
        if (!StringUtils.hasText(current)) {
            return "A";
        }
        char[] chars = current.toCharArray();
        for (int i = chars.length - 1; i >= 0; i--) {
            if (chars[i] == 'Z') {
                chars[i] = 'A';
            } else {
                chars[i] = (char) (chars[i] + 1);
                return new String(chars);
            }
        }
        return "A" + new String(chars);
    }

    private Specification<Part> buildSpecification(String keyword, LifecycleState state,
                                                   String category) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (StringUtils.hasText(keyword)) {
                String like = "%" + keyword.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("partNumber")), like),
                        cb.like(cb.lower(root.get("name")), like)));
            }
            if (state != null) {
                predicates.add(cb.equal(root.get("lifecycleState"), state));
            }
            if (StringUtils.hasText(category)) {
                predicates.add(cb.equal(root.get("category"), category));
            }
            return predicates.isEmpty() ? cb.conjunction() : cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
