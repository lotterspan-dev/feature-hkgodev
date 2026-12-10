package com.shopflow.identity.application;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopflow.common.audit.Audited;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.DomainException.FieldViolation;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.identity.domain.Role;
import com.shopflow.identity.domain.User;
import com.shopflow.identity.domain.port.Users;

/**
 * Đặt vai trò (PUT /users/{id}/roles, FR-17). BR-23: luôn còn ít nhất một ADMIN; ADMIN không tự bỏ quyền
 * ADMIN của mình. Vi phạm trả 409 LAST_ADMIN.
 */
@Service
public class RoleService {

    private final Users users;

    public RoleService(Users users) {
        this.users = users;
    }

    @Transactional
    @Audited(action = "USER_ROLES_CHANGE", resourceType = "USER")
    public User setRoles(UUID targetId, Set<Role> roles, UUID callerId) {
        if (roles == null || roles.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Roles must not be empty",
                    List.of(new FieldViolation("roles", "validation.roles.required")));
        }
        long admins = users.lockAndCountAdmins();   // khóa trước khi đọc người đích: thứ tự khóa cố định
        User target = users.find(targetId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "User " + targetId + " not found"));
        boolean removesAdmin = target.isAdmin() && !roles.contains(Role.ADMIN);
        if (removesAdmin && (targetId.equals(callerId) || admins <= 1)) {
            throw new DomainException(ErrorCode.LAST_ADMIN, "Refusing to remove ADMIN from " + targetId);
        }
        users.replaceRoles(targetId, roles);
        return new User(target.id(), target.email(), target.passwordHash(), target.fullName(), target.enabled(), roles,
                target.createdAt());
    }
}
