package com.kiments.auth.users;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;

/** Minimal author labels for operational history, without account-management data. */
@RestController
@RequestMapping("/api/v1/users/display-names")
public class UserDisplayNamesController {
 private final UserRepository users;
 public UserDisplayNamesController(UserRepository users){this.users=users;}
 public record Request(@NotNull @Size(min=1,max=100) List<@NotNull UUID> ids){}
 public record Name(UUID id,String name){}
 @PostMapping
 @PreAuthorize("hasRole('ADMIN') or hasAuthority('MOVEMENT_READ')")
 @Transactional(readOnly=true)
 public List<Name> resolve(@Valid @RequestBody Request request){
  return users.findAllById(new LinkedHashSet<>(request.ids())).stream().map(user->new Name(user.getId(),(Objects.toString(user.getFirstName(),"")+" "+Objects.toString(user.getLastName(),"")).trim())).filter(name->!name.name().isBlank()).toList();
 }
}
