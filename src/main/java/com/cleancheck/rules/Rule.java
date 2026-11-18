package com.cleancheck.rules;

import com.cleancheck.analysis.Warning;

import java.util.List;

public interface Rule {

    String getName();

    List<Warning> analyze(String fileName, String source);
}
