package ro.demo.usersbackend.dto;

import java.util.List;

public record AccountResponse(Long id, String username, boolean online, List<RoleResponse> roles) {
}
