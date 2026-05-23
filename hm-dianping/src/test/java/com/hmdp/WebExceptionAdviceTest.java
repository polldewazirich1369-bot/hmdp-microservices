package com.hmdp;

import com.hmdp.config.WebExceptionAdvice;
import com.hmdp.dto.Result;
import com.hmdp.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WebExceptionAdviceTest {

    private final WebExceptionAdvice advice = new WebExceptionAdvice();

    @Test
    void handleBusinessException() {
        Result result = advice.handleBusinessException(new BusinessException("业务错误"));
        assertFalse(result.getSuccess());
        assertEquals("业务错误", result.getErrorMsg());
    }
}
