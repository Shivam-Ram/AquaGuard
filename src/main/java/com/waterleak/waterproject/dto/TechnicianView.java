package com.waterleak.waterproject.dto;

import com.waterleak.waterproject.model.UserAccount;

public record TechnicianView(Long id, String name, String email, String phone) {
    public static TechnicianView from(UserAccount user) {
        return new TechnicianView(user.getId(), user.getName(), user.getEmail(), user.getPhone());
    }
}
