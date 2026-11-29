package com.ibs;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;
class SupportWorkspaceFilterTest {
 @Test void anonymousLegacyApiDenied() throws Exception{
  for(String path:java.util.List.of("/api/work","/api/work/PRB0001001","/api/support/tickets")){
   var req=new MockHttpServletRequest("GET",path);req.setServletPath(path);var res=new MockHttpServletResponse();
   new SupportWorkspaceFilter().doFilter(req,res,new MockFilterChain());assertEquals(401,res.getStatus());
  }
 }
 @Test void machineIntegrationNotIntercepted() throws Exception{
  var req=new MockHttpServletRequest("POST","/api/integration/autosys/incidents");req.setServletPath("/api/integration/autosys/incidents");
  var chain=new MockFilterChain();new SupportWorkspaceFilter().doFilter(req,new MockHttpServletResponse(),chain);assertSame(req,chain.getRequest());
 }
}
