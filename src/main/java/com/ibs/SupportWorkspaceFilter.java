package com.ibs;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;
@Component
public class SupportWorkspaceFilter extends OncePerRequestFilter {
 static final Set<String> PAGES=Set.of("/","/index.html","/work.html","/knowledge.html","/changes.html","/inventory.html","/operations.html");
 @Override protected void doFilterInternal(HttpServletRequest r,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
  String p=r.getServletPath();
  boolean page=PAGES.contains(p),api=(p.startsWith("/api/support/")&&!Set.of("/api/support/login","/api/support/logout").contains(p))||p.equals("/api/work")||p.startsWith("/api/work/");
  if(!page&&!api){chain.doFilter(r,res);return;}
  res.setHeader("Cache-Control","no-store");
  try{
   if(!SupportPortalController.authorized(r)){if(page)res.sendRedirect("/login.html");else res.sendError(401);return;}
   if(api&&!Set.of("GET","HEAD","OPTIONS").contains(r.getMethod())){
    String site=r.getHeader("Sec-Fetch-Site");
    if(!"1".equals(r.getHeader("X-Support-Action"))||(site!=null&&!Set.of("same-origin","none").contains(site))){res.sendError(403);return;}
    // L1 may create incidents; other mutations require elevated support role.
    boolean l1Create=p.equals("/api/support/tickets")&&r.getMethod().equals("POST");
    if(!l1Create&&!Set.of("L2_SUPPORT","L3_SUPPORT").contains(r.getSession(false).getAttribute("supportRole"))){res.sendError(403);return;}
   }
  }catch(ResponseStatusException e){res.sendError(e.getStatusCode().value(),"Support authorization unavailable");return;}
  chain.doFilter(r,res);
 }
}
