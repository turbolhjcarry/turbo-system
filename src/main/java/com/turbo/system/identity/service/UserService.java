package com.turbo.system.identity.service;

import com.turbo.system.common.api.PageResponse;
import com.turbo.system.common.error.BusinessException;
import com.turbo.system.common.error.ErrorCode;
import com.turbo.system.common.security.SecurityUtils;
import com.turbo.system.identity.dto.CreateUserRequest;
import com.turbo.system.identity.dto.UserResponse;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private static final int MAX_PAGE_SIZE = 100;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public UserResponse create(CreateUserRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new BusinessException(ErrorCode.USERNAME_TAKEN);
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new BusinessException(ErrorCode.EMAIL_TAKEN);
        }
        User user = new User();
        user.setUsername(request.username());
        user.setEmail(request.email());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName());
        user.setRole(request.role());
        user.setEnabled(true);
        return UserResponse.from(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<User> users = userRepository.findAll(
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "id")));
        return PageResponse.of(users, UserResponse::from);
    }

    @Transactional
    public UserResponse updateRole(Long id, Role role) {
        User user = requireUser(id);
        if (Objects.equals(user.getId(), SecurityUtils.currentUser().id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "不能修改自己的角色");
        }
        user.setRole(role);
        return UserResponse.from(userRepository.save(user));
    }

    @Transactional
    public UserResponse updateEnabled(Long id, boolean enabled) {
        User user = requireUser(id);
        if (!enabled && Objects.equals(user.getId(), SecurityUtils.currentUser().id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "不能禁用自己的账号");
        }
        user.setEnabled(enabled);
        return UserResponse.from(userRepository.save(user));
    }

    private User requireUser(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }
}
