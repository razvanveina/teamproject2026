package ro.demo.usersbackend.controller;

import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import ro.demo.usersbackend.dto.AccountResponse;
import ro.demo.usersbackend.dto.CreateAccountRequest;
import ro.demo.usersbackend.dto.RoleResponse;
import ro.demo.usersbackend.service.AccountService;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {
	private static final Logger log = LogManager.getLogger(AccountController.class);
	private final AccountService accountService;

	public AccountController(AccountService accountService) {
		this.accountService = accountService;
	}

	@GetMapping
	public List<AccountResponse> findAll() {
		return accountService.findAll();
	}

	@GetMapping("/roles")
	public List<RoleResponse> findRoles() {
		return accountService.findRoles();
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public AccountResponse create(@Valid @RequestBody CreateAccountRequest request) {
		log.info("Accounts: create account {}", request.username());
		return accountService.create(request);
	}
	
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Long id, Authentication authentication) {
		log.info("Accounts: {} deletes account {}", authentication.getName(), id);
		accountService.delete(id, authentication.getName());
	}
	
	@PostMapping("/{id}/roles/{roleId}")
	public AccountResponse addRole(@PathVariable Long id, @PathVariable Long roleId, Authentication authentication) {
		log.info("Accounts: {} adds role {} to account {}", authentication.getName(), roleId, id);
		return accountService.addRole(id, roleId);
	}

	@DeleteMapping("/{id}/roles/{roleId}")
	public AccountResponse removeRole(@PathVariable Long id, @PathVariable Long roleId,
			Authentication authentication) {
		log.info("Accounts: {} removes role {} from account {}", authentication.getName(), roleId, id);
		return accountService.removeRole(id, roleId, authentication.getName());
	}

	@PostMapping("/heartbeat")
	public void heartbeat(Authentication authentication) {
		accountService.heartbeat(authentication.getName());
	}

	@PostMapping("/logout")
	public void logout(Authentication authentication) {
		log.info("Accounts: {} logged out", authentication.getName());
		accountService.logout(authentication.getName());
	}
}
