package com.lautarorisso.eCommerce_api.mapper;

import com.lautarorisso.eCommerce_api.dto.request.CreateCategoryRequest;
import com.lautarorisso.eCommerce_api.dto.response.CategoryDto;
import com.lautarorisso.eCommerce_api.model.CategoryEntity;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-10T01:14:05+0000",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Eclipse Adoptium)"
)
@Component
public class CategoryMapperImpl implements CategoryMapper {

    @Override
    public CategoryDto toDto(CategoryEntity entity) {
        if ( entity == null ) {
            return null;
        }

        Long id = null;
        String name = null;

        id = entity.getId();
        name = entity.getName();

        CategoryDto categoryDto = new CategoryDto( id, name );

        return categoryDto;
    }

    @Override
    public CategoryEntity toEntity(CreateCategoryRequest request) {
        if ( request == null ) {
            return null;
        }

        String name = null;

        name = request.name();

        CategoryEntity categoryEntity = new CategoryEntity( name );

        return categoryEntity;
    }
}
