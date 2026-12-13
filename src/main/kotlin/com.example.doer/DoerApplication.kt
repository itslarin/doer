package com.example.doer

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class DoerApplication

fun main(args: Array<String>) {
    runApplication<DoerApplication>(*args)
}