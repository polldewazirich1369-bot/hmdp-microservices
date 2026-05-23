package com.hmdp.utils;

import com.hmdp.annotation.RequireRole;
import com.hmdp.dto.UserDTO;
import com.hmdp.enums.UserRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

class RoleInterceptorTest {

    private final RoleInterceptor interceptor = new RoleInterceptor();
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        UserHolder.removeUser();
    }

    @Test
    void allowsMerchantWhenRoleMatches() throws Exception {
        UserDTO user = new UserDTO();
        user.setId(2L);
        user.setRole(UserRole.MERCHANT.name());
        UserHolder.saveUser(user);

        HandlerMethod handler = handlerMethod(StubController.class, "merchantOnly");
        assertTrue(interceptor.preHandle(request, response, handler));
        assertEquals(200, response.getStatus());
    }

    @Test
    void rejectsUserWithoutRequiredRole() throws Exception {
        UserDTO user = new UserDTO();
        user.setId(4L);
        user.setRole(UserRole.USER.name());
        UserHolder.saveUser(user);

        HandlerMethod handler = handlerMethod(StubController.class, "merchantOnly");
        assertFalse(interceptor.preHandle(request, response, handler));
        assertEquals(403, response.getStatus());
    }

    @Test
    void rejectsWhenNotLoggedIn() throws Exception {
        HandlerMethod handler = handlerMethod(StubController.class, "merchantOnly");
        assertFalse(interceptor.preHandle(request, response, handler));
        assertEquals(403, response.getStatus());
    }

    private HandlerMethod handlerMethod(Class<?> type, String methodName) throws Exception {
        Method method = type.getDeclaredMethod(methodName);
        return new HandlerMethod(new StubController(), method);
    }

    static class StubController {
        @RequireRole({UserRole.MERCHANT, UserRole.ADMIN})
        public void merchantOnly() {
        }
    }
}
