package com.hmdp.api.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotifyEvent implements Serializable {
    private Long userId;
    private String type;
    private String content;
    private Long refId;
}
