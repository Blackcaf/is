package ru.itmo.vehicle.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import ru.itmo.vehicle.domain.Vehicle;

@Mapper(componentModel = "spring")
public interface VehicleMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "creationDate", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "coordinates", ignore = true)
    void copyEditableFields(Vehicle source, @MappingTarget Vehicle target);

    Vehicle copy(Vehicle source);
}
