package com.example.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.example.entity.User;
import java.util.List;

public interface UserService extends IService<User> {
    // 可以添加业务方法
    List<User> findActiveUsers();

    boolean updateUserStatus(Long userId, Integer status);
}


