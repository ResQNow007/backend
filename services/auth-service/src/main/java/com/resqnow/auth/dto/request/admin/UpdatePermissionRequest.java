
package com.resqnow.auth.dto.request.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdatePermissionRequest(

    @NotBlank
    @Size(max = 100)
    String name,

    @Size(max = 255)
    String description

) {}
