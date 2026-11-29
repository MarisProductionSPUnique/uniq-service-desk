package com.ibs;
import jakarta.servlet.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
@RestController public class SupportPortalController {
 static boolean authorized(HttpServletRequest r){
  HttpSession s=r.getSession(false);
  return s!=null&&s.getAttribute("until") instanceof Long t&&t>System.currentTimeMillis()&&s.getAttribute("supportUser") instanceof Long id&&s.getAttribute("supportRole") instanceof String role&&SupportHubClient.allowed("UNIQ_ITSM",role,id);
 }
 public record Login(String username,String password,String role){}
 @PostMapping(value="/api/support/login",consumes="application/json") public void login(HttpServletRequest r,@RequestBody Login input){
  if(input.role()==null||!SupportHubClient.ROLES.contains(input.role()))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
  long id=SupportHubClient.login("UNIQ_ITSM",input.role(),input.username(),input.password());
  HttpSession old=r.getSession(false);if(old!=null)old.invalidate();
  HttpSession s=r.getSession(true);s.setAttribute("until",System.currentTimeMillis()+1800000L);s.setAttribute("supportUser",id);s.setAttribute("supportRole",input.role());s.setAttribute("supportUsername",input.username());
 }
 @PostMapping("/api/support/logout") public void logout(HttpServletRequest r){HttpSession s=r.getSession(false);if(s!=null)s.invalidate();}
}
