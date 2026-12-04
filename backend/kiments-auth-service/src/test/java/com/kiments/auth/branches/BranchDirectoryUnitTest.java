package com.kiments.auth.branches;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.kiments.auth.exception.ApiException;
import com.kiments.auth.roles.Role;
import com.kiments.auth.security.CurrentUser;
import com.kiments.auth.shared.SecurityMutationLock;
import com.kiments.auth.users.User;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class BranchDirectoryUnitTest {

  @Mock BranchRepository repository;
  @Mock CurrentUser current;
  @Mock SecurityMutationLock lock;

  BranchServiceImpl service;

  @BeforeEach
  void setup() {
    service = new BranchServiceImpl(repository, new BranchMapper(), current, lock);
  }

  @Test
  void sellerCannotQueryForeignBranchInDirectory() {
    UUID branchA = UUID.randomUUID();
    UUID branchB = UUID.randomUUID();
    User seller = mockUser("VENTAS", branchA);
    when(current.require()).thenReturn(seller);

    assertThatThrownBy(() -> service.directory(branchB, null, null, null, true, 0, 20))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    verifyNoInteractions(repository);
  }

  @Test
  void sellerGetsOnlyAssignedBranchWithMinimalFields() {
    UUID branchA = UUID.randomUUID();
    User seller = mockUser("VENTAS", branchA);
    when(current.require()).thenReturn(seller);

    Branch branch = new Branch("SUC01");
    branch.setName("Tienda Principal");
    branch.setAddress("Dirección privada no expuesta");
    branch.setPhone("999000111");
    branch.setCity("Lima");
    branch.setBranchType(BranchType.VENTA);
    branch.setSunatCode("0001");
    branch.setEnabled(true);

    when(repository.findAll(any(Specification.class), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(branch)));

    var page = service.directory(null, null, null, null, true, 0, 20);
    assertThat(page.totalElements()).isEqualTo(1);
    assertThat(page.content()).hasSize(1);
    BranchDtos.DirectoryItem item = page.content().getFirst();
    assertThat(item.code()).isEqualTo("SUC01");
    assertThat(item.name()).isEqualTo("Tienda Principal");
    assertThat(item.sunatCode()).isEqualTo("0001");
    assertThat(item.enabled()).isTrue();
  }

  private User mockUser(String roleCode, UUID branchId) {
    Role role = mock(Role.class);
    when(role.getCode()).thenReturn(roleCode);
    User user = mock(User.class);
    when(user.getRole()).thenReturn(role);
    when(user.getBranchId()).thenReturn(branchId);
    return user;
  }
}
