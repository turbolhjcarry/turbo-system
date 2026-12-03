package com.turbo.system.bom.service;

import com.turbo.system.bom.dto.BomFlattenRow;
import com.turbo.system.bom.dto.BomLineCreateRequest;
import com.turbo.system.bom.dto.BomLineResponse;
import com.turbo.system.bom.dto.BomLineUpdateRequest;
import com.turbo.system.bom.dto.BomTreeNode;
import com.turbo.system.bom.dto.WhereUsedRow;
import com.turbo.system.bom.entity.BomLine;
import com.turbo.system.bom.repository.BomLineRepository;
import com.turbo.system.common.audit.Audited;
import com.turbo.system.common.error.BusinessException;
import com.turbo.system.common.error.ErrorCode;
import com.turbo.system.part.entity.Part;
import com.turbo.system.part.repository.PartRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class BomService {

    private static final int MIN_DEPTH_LIMIT = 1;
    private static final int MAX_DEPTH_LIMIT = 20;
    private static final int MAX_NODES = 10_000;
    private static final int QUANTITY_SCALE = 4;

    private final PartRepository partRepository;
    private final BomLineRepository bomLineRepository;

    @Transactional
    @Audited(action = "BOM_LINE_CREATE", entityType = "BOM_LINE")
    public BomLineResponse createLine(Long parentId, BomLineCreateRequest request) {
        Part parent = requirePart(parentId);
        Part child = requirePart(request.childPartId());

        if (parent.getId().equals(child.getId())) {
            throw new BusinessException(ErrorCode.BOM_CYCLE_DETECTED, "物料不能引用自身");
        }
        if (bomLineRepository.existsByParentPartIdAndChildPartId(parent.getId(), child.getId())) {
            throw new BusinessException(ErrorCode.BOM_LINE_EXISTS,
                    "BOM 关系已存在: " + parent.getPartNumber() + " -> " + child.getPartNumber());
        }
        if (canReach(child.getId(), parent.getId())) {
            throw new BusinessException(ErrorCode.BOM_CYCLE_DETECTED,
                    "新增后形成循环引用: " + parent.getPartNumber() + " -> " + child.getPartNumber());
        }
        requirePositiveQuantity(request.quantity());

        BomLine line = new BomLine();
        line.setParentPartId(parent.getId());
        line.setChildPartId(child.getId());
        line.setQuantity(normalize(request.quantity()));
        line.setUnit(StringUtils.hasText(request.unit()) ? request.unit() : child.getUnit());
        line.setFindNumber(request.findNumber());
        line.setReferenceDesignator(request.referenceDesignator());
        line.setEffectiveFrom(request.effectiveFrom());
        line.setEffectiveTo(request.effectiveTo());
        return BomLineResponse.from(bomLineRepository.save(line));
    }

    @Transactional
    @Audited(action = "BOM_LINE_UPDATE", entityType = "BOM_LINE")
    public BomLineResponse updateLine(Long lineId, BomLineUpdateRequest request) {
        BomLine line = requireLine(lineId);
        if (request.quantity() != null) {
            requirePositiveQuantity(request.quantity());
            line.setQuantity(normalize(request.quantity()));
        }
        if (StringUtils.hasText(request.unit())) {
            line.setUnit(request.unit());
        }
        if (request.findNumber() != null) {
            line.setFindNumber(request.findNumber());
        }
        if (request.referenceDesignator() != null) {
            line.setReferenceDesignator(request.referenceDesignator());
        }
        if (request.effectiveFrom() != null) {
            line.setEffectiveFrom(request.effectiveFrom());
        }
        if (request.effectiveTo() != null) {
            line.setEffectiveTo(request.effectiveTo());
        }
        return BomLineResponse.from(bomLineRepository.save(line));
    }

    @Transactional
    @Audited(action = "BOM_LINE_DELETE", entityType = "BOM_LINE")
    public void deleteLine(Long lineId) {
        bomLineRepository.delete(requireLine(lineId));
    }

    @Transactional(readOnly = true)
    public BomTreeNode tree(Long partId, int maxDepth) {
        int limit = normalizeDepth(maxDepth);
        Part root = requirePart(partId);
        Set<Long> path = new LinkedHashSet<>();
        path.add(root.getId());
        return buildNode(root, BigDecimal.ONE.setScale(QUANTITY_SCALE, RoundingMode.HALF_UP), 1, limit, path);
    }

    @Transactional(readOnly = true)
    public List<BomFlattenRow> flatten(Long partId, int maxDepth) {
        int limit = normalizeDepth(maxDepth);
        Part root = requirePart(partId);

        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        Deque<Frame> stack = new ArrayDeque<>();
        stack.push(new Frame(root.getId(), BigDecimal.ONE, List.of(root.getId()), 1));
        int visited = 0;

        while (!stack.isEmpty()) {
            Frame frame = stack.pop();
            if (++visited > MAX_NODES) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "BOM 展开节点数超过上限 " + MAX_NODES);
            }
            if (frame.depth() >= limit) {
                continue;
            }
            for (BomLine line : bomLineRepository.findByParentPartIdOrderByIdAsc(frame.partId())) {
                Long childId = line.getChildPartId();
                if (frame.path().contains(childId)) {
                    throw new BusinessException(ErrorCode.BOM_CYCLE_DETECTED,
                            "BOM 结构存在循环引用: partId=" + childId);
                }
                BigDecimal total = frame.quantity().multiply(line.getQuantity())
                        .setScale(QUANTITY_SCALE, RoundingMode.HALF_UP);
                totals.merge(childId, total, BigDecimal::add);
                List<Long> path = new ArrayList<>(frame.path());
                path.add(childId);
                stack.push(new Frame(childId, total, path, frame.depth() + 1));
            }
        }

        Map<Long, Part> parts = loadParts(totals.keySet());
        return totals.entrySet().stream()
                .filter(entry -> parts.containsKey(entry.getKey()))
                .map(entry -> {
                    Part part = parts.get(entry.getKey());
                    return new BomFlattenRow(part.getId(), part.getPartNumber(), part.getName(),
                            entry.getValue().setScale(QUANTITY_SCALE, RoundingMode.HALF_UP),
                            part.getUnit());
                })
                .sorted(Comparator.comparing(BomFlattenRow::partNumber))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WhereUsedRow> whereUsed(Long partId, boolean recursive, int maxDepth) {
        int limit = normalizeDepth(maxDepth);
        Part target = requirePart(partId);

        Map<Long, BigDecimal> quantities = new LinkedHashMap<>();
        Map<Long, Integer> depths = new LinkedHashMap<>();
        Set<Long> expanded = new HashSet<>();
        Deque<Node> queue = new ArrayDeque<>();
        queue.add(new Node(target.getId(), 0));
        expanded.add(target.getId());

        while (!queue.isEmpty()) {
            Node node = queue.poll();
            if (node.depth() >= limit) {
                continue;
            }
            for (BomLine line : bomLineRepository.findByChildPartId(node.partId())) {
                Long parentId = line.getParentPartId();
                if (parentId.equals(target.getId())) {
                    continue;
                }
                int depth = node.depth() + 1;
                if (!quantities.containsKey(parentId)) {
                    quantities.put(parentId, normalize(line.getQuantity()));
                    depths.put(parentId, depth);
                }
                if (recursive && expanded.add(parentId)) {
                    queue.add(new Node(parentId, depth));
                }
            }
        }

        Map<Long, Part> parts = loadParts(quantities.keySet());
        return quantities.entrySet().stream()
                .filter(entry -> parts.containsKey(entry.getKey()))
                .map(entry -> {
                    Part parent = parts.get(entry.getKey());
                    return new WhereUsedRow(parent.getId(), parent.getPartNumber(), parent.getName(),
                            entry.getValue(), depths.get(entry.getKey()));
                })
                .sorted(Comparator.comparing(WhereUsedRow::depth)
                        .thenComparing(WhereUsedRow::parentPartNumber))
                .toList();
    }

    private BomTreeNode buildNode(Part part, BigDecimal quantity, int depth, int limit, Set<Long> path) {
        List<BomTreeNode> children = new ArrayList<>();
        if (depth < limit) {
            List<BomLine> lines = bomLineRepository.findByParentPartIdOrderByIdAsc(part.getId());
            Map<Long, Part> parts = loadParts(lines.stream().map(BomLine::getChildPartId).toList());
            for (BomLine line : lines) {
                Long childId = line.getChildPartId();
                if (path.contains(childId)) {
                    throw new BusinessException(ErrorCode.BOM_CYCLE_DETECTED,
                            "BOM 结构存在循环引用: partId=" + childId);
                }
                Part child = parts.get(childId);
                if (child == null) {
                    continue;
                }
                path.add(childId);
                children.add(buildNode(child, normalize(line.getQuantity()), depth + 1, limit, path));
                path.remove(childId);
            }
        }
        return new BomTreeNode(part.getId(), part.getPartNumber(), part.getName(),
                part.getCurrentRevision(), quantity, children);
    }

    private boolean canReach(Long fromPartId, Long targetPartId) {
        Deque<Long> stack = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        stack.push(fromPartId);
        while (!stack.isEmpty()) {
            Long current = stack.pop();
            if (!visited.add(current)) {
                continue;
            }
            for (BomLine line : bomLineRepository.findByParentPartIdOrderByIdAsc(current)) {
                Long childId = line.getChildPartId();
                if (childId.equals(targetPartId)) {
                    return true;
                }
                stack.push(childId);
            }
        }
        return false;
    }

    private Map<Long, Part> loadParts(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return partRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Part::getId, Function.identity()));
    }

    private Part requirePart(Long id) {
        return partRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PART_NOT_FOUND,
                        "物料不存在: id=" + id));
    }

    private BomLine requireLine(Long id) {
        return bomLineRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOM_LINE_NOT_FOUND,
                        "BOM 行不存在: id=" + id));
    }

    private static void requirePositiveQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "用量必须大于 0");
        }
    }

    private static BigDecimal normalize(BigDecimal value) {
        return value.setScale(QUANTITY_SCALE, RoundingMode.HALF_UP);
    }

    private static int normalizeDepth(int maxDepth) {
        if (maxDepth < MIN_DEPTH_LIMIT || maxDepth > MAX_DEPTH_LIMIT) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "maxDepth 必须在 " + MIN_DEPTH_LIMIT + "~" + MAX_DEPTH_LIMIT + " 之间");
        }
        return maxDepth;
    }

    private record Frame(Long partId, BigDecimal quantity, List<Long> path, int depth) {
    }

    private record Node(Long partId, int depth) {
    }
}
