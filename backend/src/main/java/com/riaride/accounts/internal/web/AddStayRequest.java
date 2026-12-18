package com.riaride.accounts.internal.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// A returning guest's new stay code. toString hides it (QA Manual 3.4).
record AddStayRequest(@NotBlank @Size(max = 32) String stayCode) {

  @Override
  public String toString() {
    return "AddStayRequest[stayCode=********]";
  }
}
