package com.zhirong.brain.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import java.util.UUID;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleBadRequest(IllegalArgumentException exception) {
        return ApiResponse.fail(exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> invalidFields(MethodArgumentNotValidException exception) {
        String message=exception.getBindingResult().getFieldErrors().stream().map(e->e.getField()+"："+e.getDefaultMessage()).distinct().collect(java.util.stream.Collectors.joining("；"));
        return ApiResponse.fail(message.isBlank()?"请核对必填字段和金额格式":message);
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> invalidJson(HttpMessageNotReadableException exception){return ApiResponse.fail("请求格式不正确，请核对日期、金额和必填字段后重试");}
    @ExceptionHandler(EmptyResultDataAccessException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> missingBusiness(EmptyResultDataAccessException exception){return ApiResponse.fail("业务记录不存在、会话已过期或已被其他操作处理，请刷新办理状态后重新核对");}
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ApiResponse<Void> conflict(DataIntegrityViolationException exception){log.warn("业务数据约束冲突",exception);return ApiResponse.fail("资料编码重复、业务已提交或字段不符合约束，请刷新并核对，避免重复办理");}
    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiResponse<Void> missingEndpoint(NoResourceFoundException exception){return ApiResponse.fail("接口不存在或后端尚未加载新版本，请核对服务地址并重启更新后的后端");}

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ApiResponse<Void> handleUnexpected(Exception exception) {
        String incident=UUID.randomUUID().toString().substring(0,8);
        log.error("未处理的服务异常，编号 {}",incident,exception);
        return ApiResponse.fail("服务器内部错误，排查编号："+incident+"。请保留当前单号，勿重复提交");
    }
}

