package com.awesomecopilot.jackson;

import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.module.SimpleModule;
import com.awesomecopilot.common.lang.utils.IOUtils;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class NestedObjectMapTest {

	@Test
	public void usingAnnotationsTest() throws JacksonException {
	    Product product = new ObjectMapper()
	      .readerFor(Product.class)
	      .readValue(IOUtils.readClassPathFileAsString("nested-object.json"));
	 
	    assertEquals(product.getName(), "The Best Product");
	    assertEquals(product.getBrandName(), "ACME Products");
	    assertEquals(product.getOwnerName(), "Ultimate Corp, Inc.");
	}
	
	@Test
	public void usingJsonNodeTest() throws JacksonException {
	    JsonNode productNode = new ObjectMapper().readTree(IOUtils.readClassPathFileAsString("nested-object.json"));
	 
	    Product product = new Product();
	    product.setId(productNode.get("id").textValue());
	    product.setName(productNode.get("name").textValue());
	    product.setBrandName(productNode.get("brand").get("name").textValue());
	    product.setOwnerName(productNode.get("brand").get("owner").get("name").textValue());
	 
	    assertEquals(product.getName(), "The Best Product");
	    assertEquals(product.getBrandName(), "ACME Products");
	    assertEquals(product.getOwnerName(), "Ultimate Corp, Inc.");
	}
	
	@Test
	public void usingDeserializerManuallyRegisteredTest()
	 throws JacksonException {
	  
	    ObjectMapper mapper = new ObjectMapper();
	    SimpleModule module = new SimpleModule();
	    module.addDeserializer(Product.class, new ProductDeserializer());
	    mapper = mapper.rebuild().addModule(module).build();
	 
	    Product product = mapper.readValue(IOUtils.readClassPathFileAsString("nested-object.json"), Product.class);
	  
	    assertEquals(product.getName(), "The Best Product");
	    assertEquals(product.getBrandName(), "ACME Products");
	    assertEquals(product.getOwnerName(), "Ultimate Corp, Inc.");
	}
	
	/**
	 * 需要在Product类上标注
	 * @JsonDeserialize(using = ProductDeserializer.class)
	 * @throws IOException
	 */
	@Test
	public void usingDeserializerAutoRegisteredTest()
	  throws JacksonException {
	  
	    ObjectMapper mapper = new ObjectMapper();
	    Product product = mapper.readValue(IOUtils.readClassPathFileAsString("nested-object.json"), Product.class);
	 
	    assertEquals(product.getName(), "The Best Product");
	    assertEquals(product.getBrandName(), "ACME Products");
	    assertEquals(product.getOwnerName(), "Ultimate Corp, Inc.");
	}
	
	public static class Product {

		private String id;
		private String name;
		private String brandName;
		private String ownerName;

		@JsonProperty("brand")
		private void unpackNested(Map<String, Object> brand) {
			this.brandName = (String) brand.get("name");
			Map<String, String> owner = (Map<String, String>) brand.get("owner");
			this.ownerName = owner.get("name");
		}

		public String getId() {
			return id;
		}

		public void setId(String id) {
			this.id = id;
		}

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public String getBrandName() {
			return brandName;
		}

		public void setBrandName(String brandName) {
			this.brandName = brandName;
		}

		public String getOwnerName() {
			return ownerName;
		}

		public void setOwnerName(String ownerName) {
			this.ownerName = ownerName;
		}

	}
	
	public static class ProductDeserializer extends StdDeserializer<Product> {
		 
	    public ProductDeserializer() {
	        this(null);
	    }
	 
	    public ProductDeserializer(Class<?> vc) {
	        super(vc);
	    }
	 
	    @Override
	    public Product deserialize(JsonParser jp, DeserializationContext ctxt) 
	      throws JacksonException {
	  
	        JsonNode productNode = jp.readValueAsTree();
	        Product product = new Product();
	        product.setId(productNode.get("id").textValue());
	        product.setName(productNode.get("name").textValue());
	        product.setBrandName(productNode.get("brand")
	          .get("name").textValue());
	        product.setOwnerName(productNode.get("brand").get("owner")
	          .get("name").textValue());        
	        return product;
	    }
	}
}
