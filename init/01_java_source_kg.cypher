// A fictional Java repository represented using the java-source ontology vocabulary.
MERGE (repo:Repository {uri: 'https://example.org/example-repository#repo'})
SET repo.name = 'example-repository'

MERGE (serviceFile:SourceFile {uri: 'https://example.org/example-repository#serviceFile'})
SET serviceFile.path = 'src/main/java/com/example/OrderService.java'
MERGE (baseFile:SourceFile {uri: 'https://example.org/example-repository#baseFile'})
SET baseFile.path = 'src/main/java/com/example/BaseService.java'
MERGE (interfaceFile:SourceFile {uri: 'https://example.org/example-repository#interfaceFile'})
SET interfaceFile.path = 'src/main/java/com/example/OrderProcessor.java'

MERGE (pkg:Package {uri: 'https://example.org/example-repository#examplePackage'})
SET pkg.qualifiedName = 'com.example'
MERGE (service:Type:Class {uri: 'https://example.org/example-repository#orderService'})
SET service.name = 'OrderService', service.qualifiedName = 'com.example.OrderService'
MERGE (base:Type:Class {uri: 'https://example.org/example-repository#baseService'})
SET base.name = 'BaseService', base.qualifiedName = 'com.example.BaseService'
MERGE (interface:Type:Interface {uri: 'https://example.org/example-repository#orderProcessor'})
SET interface.name = 'OrderProcessor', interface.qualifiedName = 'com.example.OrderProcessor'

MERGE (place:Method {uri: 'https://example.org/example-repository#placeOrder'})
SET place.name = 'placeOrder', place.signature = 'placeOrder(java.lang.String)'
MERGE (validate:Method {uri: 'https://example.org/example-repository#validateOrder'})
SET validate.name = 'validateOrder', validate.signature = 'validateOrder(java.lang.String)'
MERGE (field:Field {uri: 'https://example.org/example-repository#orderCount'})
SET field.name = 'orderCount'

MERGE (repo)-[:containsFile]->(serviceFile)
MERGE (repo)-[:containsFile]->(baseFile)
MERGE (repo)-[:containsFile]->(interfaceFile)
MERGE (serviceFile)-[:declaresType]->(service)
MERGE (baseFile)-[:declaresType]->(base)
MERGE (interfaceFile)-[:declaresType]->(interface)
MERGE (service)-[:inPackage]->(pkg)
MERGE (base)-[:inPackage]->(pkg)
MERGE (interface)-[:inPackage]->(pkg)
MERGE (service)-[:hasMethod]->(place)
MERGE (service)-[:hasMethod]->(validate)
MERGE (service)-[:hasField]->(field)
MERGE (service)-[:extendsType]->(base)
MERGE (service)-[:implementsInterface]->(interface)
MERGE (place)-[:calls]->(validate);
