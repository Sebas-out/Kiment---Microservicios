package com.kiments.auth.users;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import jakarta.validation.Validation;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
@SpringJUnitConfig(UserDisplayNamesControllerTest.Config.class)
class UserDisplayNamesControllerTest {
 @Configuration @EnableMethodSecurity static class Config {
  @Bean UserRepository users(){return mock(UserRepository.class);}
  @Bean UserDisplayNamesController controller(UserRepository users){return new UserDisplayNamesController(users);}
 }
 @Autowired UserDisplayNamesController controller;@Autowired UserRepository users;
 @BeforeEach void setup(){reset(users);SecurityContextHolder.clearContext();}
 @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
 void authenticate(String permission){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("operator","unused",List.of(new SimpleGrantedAuthority(permission))));}
 @Test void warehouseReadersReceiveOnlyIdAndNameIncludingInactiveAuthors(){
  authenticate("MOVEMENT_READ");var id=UUID.randomUUID();var user=mock(User.class);
  when(user.getId()).thenReturn(id);when(user.getFirstName()).thenReturn("Bryan");when(user.getLastName()).thenReturn("Salazar");when(users.findAllById(any())).thenReturn(List.of(user));
  var result=controller.resolve(new UserDisplayNamesController.Request(List.of(id)));
  assertEquals("Bryan Salazar",result.getFirst().name());
  var json=new ObjectMapper().valueToTree(result.getFirst());assertEquals(2,json.size());assertTrue(json.has("id"));assertTrue(json.has("name"));verify(user,never()).getEmail();
 }
 @Test void usersWithoutMovementReadCannotQueryNames(){authenticate("SALE_READ");assertThrows(AccessDeniedException.class,()->controller.resolve(new UserDisplayNamesController.Request(List.of(UUID.randomUUID()))));verifyNoInteractions(users);}
 @Test void lookupRequestsAreBounded(){try(var factory=Validation.buildDefaultValidatorFactory()){
  var validator=factory.getValidator();assertFalse(validator.validate(new UserDisplayNamesController.Request(List.of())).isEmpty());
  assertFalse(validator.validate(new UserDisplayNamesController.Request(Collections.nCopies(101,UUID.randomUUID()))).isEmpty());
  assertTrue(validator.validate(new UserDisplayNamesController.Request(List.of(UUID.randomUUID()))).isEmpty());
 }}
}
